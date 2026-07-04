package com.yugo.routing.service;

import com.yugo.routing.client.MlServiceClient;
import com.yugo.routing.dto.response.MlRankResponseDTO;
import com.yugo.routing.model.enums.RankPreference;
import com.yugo.routing.model.journey.Journey;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@Slf4j
@RequiredArgsConstructor
public class JourneyRankerService {

    private final MlServiceClient mlClient;

    /**
     * Rank journeys by user preference.
     * Tries ML ranker first (FASTEST/BALANCED only); falls back to heuristic.
     */
    public List<Journey> rank(List<Journey> journeys, RankPreference preference) {
        if (journeys.size() <= 1) return journeys;

        // ML ranker is preference-agnostic — only try for FASTEST / BALANCED
        if (preference == RankPreference.FASTEST || preference == RankPreference.BALANCED) {
            try {
                List<Map<String, Object>> features = new ArrayList<>();
                for (Journey j : journeys) {
                    features.add(toFeatureMap(j, preference));
                }
                Map<String, Object> req = new HashMap<>();
                req.put("journeys", features);
                req.put("preference", preference.name());

                MlRankResponseDTO response = mlClient.rankJourneys(req);

                if (response != null && response.isMlUsed() && response.getRankedIndices() != null) {
                    List<Journey> ranked = new ArrayList<>();
                    for (int idx : response.getRankedIndices()) {
                        if (idx >= 0 && idx < journeys.size()) {
                            ranked.add(journeys.get(idx));
                        }
                    }
                    if (!ranked.isEmpty()) {
                        log.debug("ML ranking applied ({} journeys, preference={})", ranked.size(), preference);
                        return dropDominated(ranked);
                    }
                }
            } catch (Exception e) {
                log.warn("ML ranker unavailable, falling back to heuristic: {}", e.getMessage());
            }
        }

        return dropDominated(heuristicRank(journeys, preference));
    }

    /**
     * Keep only journeys worth showing: drop any that another journey beats (or ties) on
     * time, fare AND transfers all at once (Pareto dominance), and collapse exact-metric
     * ties. A direct 0-transfer ride makes strictly-slower, pricier transfer options noise —
     * alternatives survive only when they genuinely trade one axis off against another.
     * Input order (rank order) is preserved.
     */
    private List<Journey> dropDominated(List<Journey> ordered) {
        List<Journey> kept = new ArrayList<>();
        java.util.Set<String> seenMetrics = new java.util.HashSet<>();
        for (Journey b : ordered) {
            String sig = b.getTotalTimeSeconds() + ":" + b.getTotalFareNpr() + ":" + b.getNumTransfers();
            if (!seenMetrics.add(sig)) continue;                 // identical time/fare/transfers → keep first only
            boolean dominated = ordered.stream().anyMatch(a -> a != b && dominates(a, b));
            if (!dominated) kept.add(b);
        }
        return kept.isEmpty() ? ordered.subList(0, 1) : kept;
    }

    private boolean dominates(Journey a, Journey b) {
        boolean noWorse = a.getTotalTimeSeconds() <= b.getTotalTimeSeconds()
                && a.getTotalFareNpr() <= b.getTotalFareNpr()
                && a.getNumTransfers() <= b.getNumTransfers();
        boolean strictlyBetter = a.getTotalTimeSeconds() < b.getTotalTimeSeconds()
                || a.getTotalFareNpr() < b.getTotalFareNpr()
                || a.getNumTransfers() < b.getNumTransfers();
        return noWorse && strictlyBetter;
    }

    private List<Journey> heuristicRank(List<Journey> journeys, RankPreference preference) {
        return switch (preference) {
            case CHEAPEST -> journeys.stream()
                    .sorted(Comparator
                            .comparingInt(Journey::getTotalFareNpr)
                            .thenComparingInt(Journey::getTotalTimeSeconds)
                            .thenComparingInt(Journey::getNumTransfers))
                    .toList();

            case FEWEST_TRANSFERS -> journeys.stream()
                    .sorted(Comparator
                            .comparingInt(Journey::getNumTransfers)
                            .thenComparingInt(Journey::getTotalTimeSeconds)
                            .thenComparingInt(Journey::getTotalFareNpr))
                    .toList();

            case BALANCED -> {
                int maxTime      = journeys.stream().mapToInt(Journey::getTotalTimeSeconds).max().orElse(1);
                int maxFare      = journeys.stream().mapToInt(Journey::getTotalFareNpr).max().orElse(1);
                int maxTransfers = journeys.stream().mapToInt(Journey::getNumTransfers).max().orElse(1);
                yield journeys.stream()
                        .peek(j -> j.setScore(balancedScore(j, maxTime, maxFare, maxTransfers)))
                        .sorted(Comparator.comparingDouble(Journey::getScore))
                        .toList();
            }

            // FASTEST (default): time → transfers → fare
            default -> journeys.stream()
                    .sorted(Comparator
                            .comparingInt(Journey::getTotalTimeSeconds)
                            .thenComparingInt(Journey::getNumTransfers)
                            .thenComparingInt(Journey::getTotalFareNpr))
                    .toList();
        };
    }

    /** Lower = better. Three equal-weight normalised dimensions (0–1 each). */
    private double balancedScore(Journey j, int maxTime, int maxFare, int maxTransfers) {
        double t = maxTime      > 0 ? (double) j.getTotalTimeSeconds() / maxTime      : 0;
        double f = maxFare      > 0 ? (double) j.getTotalFareNpr()     / maxFare      : 0;
        double x = maxTransfers > 0 ? (double) j.getNumTransfers()     / maxTransfers : 0;
        return (t + f + x) / 3.0;
    }

    private Map<String, Object> toFeatureMap(Journey j, RankPreference preference) {
        Map<String, Object> m = new HashMap<>();
        m.put("total_time_sec",    j.getTotalTimeSeconds());
        m.put("num_transfers",     j.getNumTransfers());
        m.put("total_walk_meters", j.getTotalWalkMeters());
        m.put("total_fare_npr",    j.getTotalFareNpr());
        m.put("confidence_tier",   j.getConfidence() != null ? j.getConfidence().ordinal() : 4);
        m.put("departure_wait_sec", 0);
        m.put("num_legs",          j.getLegs() != null ? j.getLegs().size() : 0);
        m.put("preference",        preference.name());
        return m;
    }
}
