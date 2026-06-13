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
            FareResponseDTO resp = routeClient.calculateFare(routeId, fromStopId, toStopId, userRole);
            return resp != null ? resp.getFareNpr() : 0;
        } catch (Exception e) {
            log.warn("Fare lookup failed for route {}: {}", routeId, e.getMessage());
            return 0; // fare unknown — don't fail the journey
        }
    }
}
