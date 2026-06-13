package com.yugo.routing.dto.response;

import lombok.Data;

import java.util.List;

@Data
public class MlRankResponseDTO {
    private List<Double> scores;         // score per journey, index-aligned
    private List<Integer> rankedIndices; // sorted best-first
    private boolean mlUsed;
}
