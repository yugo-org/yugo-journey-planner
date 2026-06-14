package com.yugo.routing.client;

import com.yugo.routing.dto.feign.SegmentStatsDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Optional;
import java.util.UUID;

// yugo-tracking may not exist yet — this Feign client is safe to define now.
// EtaEstimatorService catches all exceptions from it and falls through to Tier 2.
@FeignClient(name = "yugo-tracking")
public interface TrackingServiceClient {

    @GetMapping("/api/v1/tracking/segment/stats")
    Optional<SegmentStatsDTO> getSegmentStats(
            @RequestParam UUID routeId,
            @RequestParam UUID fromStopId,
            @RequestParam UUID toStopId,
            @RequestParam int lastMinutes
    );
}
