package com.yugo.routing.dto.feign;

import lombok.Data;

import java.util.UUID;

@Data
public class EtaBaselineDTo {
    private UUID routeId;
    private UUID fromStopId;
    private UUID toStopId;
    private int travelSeconds;
}
