package com.yugo.routing.service;

import com.yugo.routing.client.RouteServiceClient;
import com.yugo.routing.dto.feign.FareResponseDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class FareCalculatorService {

    private final RouteServiceClient routeClient;

    public int calculate(UUID routeId, UUID fromStopId, UUID toStopId, String userRole) {
        try {
            // Map routing role names to yugo-route UserType enum values
            String userType = switch (userRole == null ? "REGULAR" : userRole.toUpperCase()) {
                case "ELDERLY", "SENIOR" -> "SENIOR";
                case "STUDENT" -> "STUDENT";
                case "DISABLED" -> "DISABLED";
                default -> "REGULAR";
            };
            FareResponseDTO resp = routeClient.calculateFare(routeId, fromStopId, toStopId, userType);
            return resp != null && resp.getFinalFare() != null
                    ? resp.getFinalFare().intValue() : 0;
        } catch (Exception e) {
            log.warn("Fare lookup failed for route {}: {}", routeId, e.getMessage());
            return 0; // fare unknown — don't fail the journey
        }
    }
}
