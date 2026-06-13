package com.yugo.routing.model.journey;

import com.yugo.routing.model.enums.EtaTier;
import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class Journey {
    private int rank;
    private List<JourneyLeg> legs;

    // Aggregated across all legs
    private int totalTimeSeconds;
    private int totalFareNpr;
    private int numTransfers;
    private double totalWalkMeters;
    private EtaTier confidence;  // worst tier across all RIDE legs
    private double score;        // higher = better (from ML or cost function)
}
