package com.yugo.routing.dto.feign;

import lombok.Data;

@Data
public class SegmentStatsDTO {
    private double avgSpeedMps;
    private int sampleCount;
    private String freshestObservationAt;

}
