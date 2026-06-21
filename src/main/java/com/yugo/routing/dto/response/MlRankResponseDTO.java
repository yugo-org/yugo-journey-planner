package com.yugo.routing.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

@Data
public class MlRankResponseDTO {

    @JsonProperty("scores")
    private List<Double> scores;

    @JsonProperty("ranked_indices")
    private List<Integer> rankedIndices;

    @JsonProperty("ml_used")
    private boolean mlUsed;
}
