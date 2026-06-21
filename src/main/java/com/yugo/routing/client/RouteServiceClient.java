package com.yugo.routing.client;

import com.yugo.routing.dto.feign.FareResponseDTO;
import com.yugo.routing.dto.feign.RouteStopDetailDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.UUID;

@FeignClient(name = "yugo-route")
public interface RouteServiceClient {

    // Returns all route-stop entries with lat/lon — used by GraphService at startup
    @GetMapping("/api/v1/routes/stops")
    List<RouteStopDetailDTO> getAllRouteStops();

    // Fare calculation — userRole must match UserType enum: REGULAR, STUDENT, SENIOR, DISABLED
    @GetMapping("/api/v1/fares/calculate")
    FareResponseDTO calculateFare(
            @RequestParam UUID routeId,
            @RequestParam UUID fromStopId,
            @RequestParam UUID toStopId,
            @RequestParam String userType
    );
}
