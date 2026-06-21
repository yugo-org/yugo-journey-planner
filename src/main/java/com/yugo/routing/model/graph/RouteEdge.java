package com.yugo.routing.model.graph;

import com.yugo.routing.model.enums.EdgeType;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class RouteEdge {
    private EdgeType type;
    /**
     * Static base cost in seconds, used as graph edge weight for A* search:
     *   RIDE     — distance/15kmh estimate (updated before each A* call)
     *   TRANSFER — 300s wait penalty (fixed)
     *   WALK     — walk_time_sec × 1.5 walk penalty (fixed)
     *
     * For RIDE edges the actual ETA is looked up after A* finds the path.
     * The static estimate is only used to guide A* toward shorter paths.
     */
    private double baseCostSeconds;
}