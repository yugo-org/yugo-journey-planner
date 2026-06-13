package com.yugo.routing.dto.feign;

import lombok.Data;

import java.util.UUID;

@Data
public class WalkingTransferDTO {
    private UUID fromStopId;
    private UUID toStopId;
    private int walkTimeSec;
    private double walkDistanceM;
}

