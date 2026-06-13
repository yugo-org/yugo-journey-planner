package com.yugo.routing.dto.request;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class MlEtaRequestDTO {
    private String routeId;      // UUID as string
    private String fromStopId;
    private String toStopId;
    private int hourOfDay;
    private int dayOfWeek;       // 1=Monday ... 7=Sunday
    private boolean isPeak;
    private double distanceKm;
    private Double avgSpeedMps;  // nullable — from yugo-tracking if available
}
