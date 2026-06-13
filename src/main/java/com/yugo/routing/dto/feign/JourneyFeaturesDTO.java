package com.yugo.routing.dto.feign;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class JourneyFeaturesDTO {
    private int totalTimeSec;
    private int numTransfers;
    private double totalWalkMeters;
    private int totalFareNpr;
    private int confidenceTier;  // EtaTier.ordinal()
    private int departurWaitSec; // 0 for now
    private int numLegs;
}
