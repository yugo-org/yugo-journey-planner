package com.yugo.routing.dto.feign;

import lombok.Data;

import java.util.UUID;

@Data
public class RouteStopDetailDTO {
    private UUID routeId;
    private UUID stopId;
    private String routeCode;
    private String stopName;
    private double lat;
    private double lon;
    private int sequence;
    private double distanceFromPrevKm;  // 0 for first stop
}
