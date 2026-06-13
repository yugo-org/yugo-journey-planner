package com.yugo.routing.model.journey;

import com.yugo.routing.model.enums.EdgeType;
import com.yugo.routing.model.enums.EtaTier;
import lombok.Builder;
import lombok.Data;

import java.util.UUID;

@Data
@Builder
public class JourneyLeg {
    private EdgeType type;

    // RIDE legs only
    private UUID routeId;
    private String routeName;
    private UUID boardStopId;
    private String boardStopName;
    private UUID alightStopId;
    private String alightStopName;
    private int etaSeconds;
    private int fareNpr;
    private EtaTier etaTier;

    // WALK legs only
    private int walkSeconds;
    private double walkMeters;

    // TRANSFER legs only
    private int waitSeconds;
}
