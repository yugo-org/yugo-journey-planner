package com.yugo.routing.dto.feign;

import lombok.Data;

import java.util.UUID;

@Data
public class RouteStopDetailDTO {
    private UUID routeId;
    private String routeCode;
    private String operatorName;
    private UUID stopId;
    private String stopName;
    private Double latitude;
    private Double longitude;
    private Integer sequence;
    private Double distanceFromStart;
}
