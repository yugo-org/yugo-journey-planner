package com.yugo.routing.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public class MlEtaRequestDTO {
    private String routeId;
    private String fromStopId;
    private String toStopId;
    private int hourOfDay;
    private int dayOfWeek;
    @JsonProperty("is_peak")
    private boolean isPeak;
    private double distanceKm;
    private Double avgSpeedMps;
}
