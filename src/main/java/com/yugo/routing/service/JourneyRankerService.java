package com.yugo.routing.service;

import com.yugo.routing.client.MlServiceClient;
import com.yugo.routing.dto.response.MlRankResponseDTO;
import com.yugo.routing.model.journey.Journey;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@Slf4j
@RequiredArgsConstructor
public class JourneyRankerService {

    private final MlServiceClient mlClient;

    /**
     * Rank journeys via yugo-ml LightGBM ranker.
     * Falls back to heuristic sort (time → transfers → fare) when ML unavailable.
     */
    public List<Journey> rank(List<Journey> journeys) {
        if (journeys.size() <= 1) return journeys;

        try {
            List<Map<String, Object>> features = new ArrayList<>();
            for (Journey j : journeys) {
                features.add(toFeatureMap(j));
            }
            Map<String, Object> request = new HashMap<>();
            request.put("journeys", features);

            MlRankResponseDTO response = mlClient.rankJourneys(request);

            if (response != null && response.isMlUsed() && response.getRankedIndices() != null) {
                List<Journey> ranked = new ArrayList<>();
                for (int idx : response.getRankedIndices()) {
                    if (idx >= 0 && idx < journeys.size()) {
                        ranked.add(journeys.get(idx));
                    }
                }
                if (!ranked.isEmpty()) {
                    log.debug("ML ranking applied to {} journeys", ranked.size());
                    return ranked;
                }
            }
        } catch (Exception e) {
            log.debug("ML ranker unavailable, falling back to heuristic: {}", e.getMessage());
        }

        return heuristicRank(journeys);
    }

    private List<Journey> heuristicRank(List<Journey> journeys) {
        return journeys.stream()
                .sorted(Comparator
                        .comparingInt(Journey::getTotalTimeSeconds)
                        .thenComparingInt(Journey::getNumTransfers)
                        .thenComparingInt(Journey::getTotalFareNpr))
                .toList();
    }

    private Map<String, Object> toFeatureMap(Journey j) {
        Map<String, Object> m = new HashMap<>();
        m.put("total_time_sec", j.getTotalTimeSeconds());
        m.put("num_transfers", j.getNumTransfers());
        m.put("total_walk_meters", j.getTotalWalkMeters());
        m.put("total_fare_npr", j.getTotalFareNpr());
        m.put("confidence_tier", j.getConfidence() != null ? j.getConfidence().ordinal() : 4);
        m.put("departure_wait_sec", 0);
        m.put("num_legs", j.getLegs() != null ? j.getLegs().size() : 0);
        return m;
    }
}
