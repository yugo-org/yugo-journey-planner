package com.yugo.routing.dto.response;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import lombok.Data;

import java.util.List;

@Data
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public class MlRankResponseDTO {
    private List<Double> scores;
    private List<Integer> rankedIndices;
    private boolean mlUsed;
}
