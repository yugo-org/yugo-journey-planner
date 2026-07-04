package com.yugo.routing.service;

import com.yugo.routing.client.MlServiceClient;
import com.yugo.routing.client.TrackingServiceClient;
import com.yugo.routing.config.RoutingProperties;
import com.yugo.routing.dto.feign.SegmentStatsDTO;
import com.yugo.routing.dto.request.MlEtaRequestDTO;
import com.yugo.routing.dto.response.MlEtaResponseDTO;
import com.yugo.routing.model.RouteSegmentBaseline;
import com.yugo.routing.model.enums.EtaTier;
import com.yugo.routing.model.journey.EtaResult;
import com.yugo.routing.repository.BaselineRepository;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
@Slf4j
@RequiredArgsConstructor
@EnableScheduling
public class EtaEstimatorService {

    private final TrackingServiceClient trackingClient;
    private final MlServiceClient mlClient;

    // Injected via @ConfigurationProperties — no @Value in lambdas
    private final RoutingProperties props;

    // Loaded at startup from yugo-route — manually measured baselines
    private final Map<String, Integer> staticBaselines = new ConcurrentHashMap<>();

    // Refreshed every 10 min from route_segment_baselines table — GPS-accumulated averages
    private final Map<String, Integer> historicalAverages = new ConcurrentHashMap<>();

    // Hour/day-agnostic mean per segment — real measured times (e.g. GPX bootstrap) where
    // we have too few samples to key by hour. Used when the exact hour+day baseline misses.
    private final Map<String, Integer> segmentBaselines = new ConcurrentHashMap<>();

    // ML health, cached: one journey estimates hundreds of edges — a /health round-trip
    // per edge is what pins the request. Check at most once per TTL window instead.
    private volatile boolean mlHealthy = false;
    private volatile long mlHealthCheckedAtMs = 0L;
    private static final long ML_HEALTH_TTL_MS = 15_000;

    // ML ETA memo: A* builds many candidate paths that reuse the same route segments,
    // so the same (segment, hour, dow) is estimated repeatedly. Cache collapses the
    // per-edge HTTP fan-out; cleared with the historical refresh below.
    private final Map<String, EtaResult> mlEtaCache = new ConcurrentHashMap<>();

    // Direct DB access for historical data (yugo_routing schema owns this table)
    private final BaselineRepository baselineRepository;

    @PostConstruct
    public void loadStaticBaselines() {
        // Loaded via EtaEstimatorService caller (GraphService hands off baselines)
        // or injected via RouteServiceClient — see note in GraphService
        log.info("Static baselines ready: {} entries", staticBaselines.size());
    }

    public void putStaticBaseline(UUID routeId, UUID fromStopId, UUID toStopId, int seconds) {
        staticBaselines.put(segmentKey(routeId, fromStopId, toStopId), seconds);
    }

    public EtaResult estimate(UUID routeId, UUID fromStopId, UUID toStopId,
                              LocalDateTime at, double distanceKm) {

        // Tier 0 — ML (XGBoost via yugo-ml)
        // isConfident=false means segment unseen in training → fall through
        String mlKey = segmentKey(routeId, fromStopId, toStopId)
                + ":" + at.getHour() + ":" + (at.getDayOfWeek().getValue() % 7);
        EtaResult cachedMl = mlEtaCache.get(mlKey);
        if (cachedMl != null) {
            return cachedMl;
        }
        try {
            if (isMlHealthy()) {
                MlEtaResponseDTO ml = mlClient.predictEta(MlEtaRequestDTO.builder()
                        .routeId(routeId.toString())
                        .fromStopId(fromStopId.toString())
                        .toStopId(toStopId.toString())
                        .hourOfDay(at.getHour())
                        .dayOfWeek(at.getDayOfWeek().getValue() % 7)  // Java 1-7 → Python 0-6
                        .isPeak(isPeakHour(at.getHour()))
                        .distanceKm(distanceKm)
                        .build());
                if (ml != null && ml.isConfident()) {
                    EtaResult r = new EtaResult(ml.getPredictedSeconds(), EtaTier.ML);
                    mlEtaCache.put(mlKey, r);
                    return r;
                }
            }
        } catch (Exception e) {
            log.warn("ML unavailable, falling to Tier 1: {}", e.getMessage());
        }

        // Tier 1 — Live GPS (yugo-tracking, last 30 min, needs ≥2 samples)
        try {
            Optional<SegmentStatsDTO> live = trackingClient
                    .getSegmentStats(routeId, fromStopId, toStopId, 30);
            if (live.isPresent() && live.get().getSampleCount() >= 2) {
                int seconds = (int)(distanceKm * 1000 / live.get().getAvgSpeedMps());
                return new EtaResult(seconds, EtaTier.LIVE);
            }
        } catch (Exception e) {
            log.debug("Tracking unavailable, falling to Tier 2: {}", e.getMessage());
        }

        // Tier 2 — Historical average from route_segment_baselines table
        // Keyed by routeId:fromStopId:toStopId:hour:dayOfWeek
        String histKey = historicalKey(routeId, fromStopId, toStopId,
                at.getHour(), at.getDayOfWeek().getValue());
        Integer historical = historicalAverages.get(histKey);
        if (historical != null) {
            return new EtaResult(historical, EtaTier.HISTORICAL);
        }

        // Tier 2b — segment mean across all hours/days (real measured time, hour unknown)
        Integer segMean = segmentBaselines.get(segmentKey(routeId, fromStopId, toStopId));
        if (segMean != null) {
            return new EtaResult(segMean, EtaTier.HISTORICAL);
        }

        // Tier 3 — Static manual measurement from yugo-route
        Integer staticVal = staticBaselines.get(segmentKey(routeId, fromStopId, toStopId));
        if (staticVal != null) {
            return new EtaResult(staticVal, EtaTier.STATIC);
        }

        // Tier 4 — Default: distance ÷ 15 km/h — always available
        int defaultSeconds = (int)(distanceKm / props.getDefault().getSpeedKmh() * 3600);
        return new EtaResult(defaultSeconds, EtaTier.DEFAULT);
    }

    /**
     * Refresh Tier 2 cache from DB every 10 minutes.
     * Reads route_segment_baselines grouped by segment + hour + dayOfWeek.
     * Only uses entries with sample_count >= 10.
     */
    @Scheduled(fixedDelay = 600_000)
    public void refreshHistoricalAverages() {
        try {
            List<RouteSegmentBaseline> baselines = baselineRepository.findAllWithMinSamples(1);
            Map<String, Integer> fresh = new HashMap<>();
            Map<String, long[]> segAgg = new HashMap<>();   // segKey -> [weightedSum, totalSamples]
            for (RouteSegmentBaseline b : baselines) {
                String key = historicalKey(b.getRouteId(), b.getFromStopId(), b.getToStopId(),
                        b.getHourOfDay(), b.getDayOfWeek());
                fresh.put(key, b.getMeanSeconds().intValue());
                String seg = segmentKey(b.getRouteId(), b.getFromStopId(), b.getToStopId());
                int n = Math.max(1, b.getSampleCount());
                long[] agg = segAgg.computeIfAbsent(seg, k -> new long[2]);
                agg[0] += (long) b.getMeanSeconds().doubleValue() * n;
                agg[1] += n;
            }
            historicalAverages.clear();
            historicalAverages.putAll(fresh);
            segmentBaselines.clear();
            segAgg.forEach((seg, agg) -> segmentBaselines.put(seg, (int) (agg[0] / agg[1])));
            log.info("Refreshed ETA baselines: {} hour-keyed, {} segment-level", fresh.size(), segmentBaselines.size());
        } catch (Exception e) {
            log.warn("Historical ETA refresh failed: {}", e.getMessage());
        }
        // Expire memoized ML ETAs so peak/off-peak shifts are picked up.
        mlEtaCache.clear();
    }

    /**
     * ML health, checked at most once per {@link #ML_HEALTH_TTL_MS}.
     * Prevents a /health round-trip on every edge of every candidate path.
     */
    private boolean isMlHealthy() {
        long now = System.currentTimeMillis();
        if (now - mlHealthCheckedAtMs > ML_HEALTH_TTL_MS) {
            try {
                Map<String, Object> health = mlClient.healthCheck();
                mlHealthy = "UP".equals(health.get("status"));
            } catch (Exception e) {
                mlHealthy = false;
            }
            mlHealthCheckedAtMs = now;
        }
        return mlHealthy;
    }

    private boolean isPeakHour(int hour) {
        return (hour >= props.getPeak().getMorningStart() && hour <= props.getPeak().getMorningEnd())
                || (hour >= props.getPeak().getEveningStart() && hour <= props.getPeak().getEveningEnd());
    }

    private String segmentKey(UUID routeId, UUID from, UUID to) {
        return routeId + ":" + from + ":" + to;
    }

    private String historicalKey(UUID routeId, UUID from, UUID to, int hour, int day) {
        return routeId + ":" + from + ":" + to + ":" + hour + ":" + day;
    }
}