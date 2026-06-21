package com.yugo.routing.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class MlEtaRequestDTO {

    @JsonProperty("route_id")
    private String routeId;

    @JsonProperty("from_stop_id")
    private String fromStopId;

    @JsonProperty("to_stop_id")
    private String toStopId;

    @JsonProperty("hour_of_day")
    private int hourOfDay;

    // Java DayOfWeek.getValue() returns 1 (Mon) – 7 (Sun); Python expects 0 (Mon) – 6 (Sun)
    @JsonProperty("day_of_week")
    private int dayOfWeek;

    @JsonProperty("is_peak")
    private boolean isPeak;

    @JsonProperty("distance_km")
    private double distanceKm;

    @JsonProperty("avg_speed_mps")
    private Double avgSpeedMps;
}
