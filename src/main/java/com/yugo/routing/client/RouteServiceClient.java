package com.yugo.routing.client;

import com.yugo.routing.dto.feign.EtaBaselineDTO;
import com.yugo.routing.dto.feign.FareResponseDTO;
import com.yugo.routing.dto.feign.RouteStopDetailDTO;
import com.yugo.routing.dto.feign.WalkingTransferDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.UUID;

@FeignClient(name = "yugo-route")
public interface RouteServiceClient {

    @GetMapping("/api/route-stops/all")
    List<RouteStopDetailDTO> getAllRouteStops();

    @GetMapping("/api/stops/walking-transfers")
    List<WalkingTransferDTO> getWalkingTransfers();

    @GetMapping("/api/eta-baselines")
    List<EtaBaselineDTO> getEtaBaselines();

    @GetMapping("/api/fares/segment")
    FareResponseDTO calculateFare(
            @RequestParam UUID routeId,
            @RequestParam UUID fromStopId,
            @RequestParam UUID toStopId,
            @RequestParam(required = false) String userRole
    );
}
