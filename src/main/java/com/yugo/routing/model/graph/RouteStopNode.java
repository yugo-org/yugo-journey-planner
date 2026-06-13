package com.yugo.routing.model.graph;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.UUID;

@Data
@AllArgsConstructor
@EqualsAndHashCode(of = {"routeId", "stopId"})
public class RouteStopNode {
    private UUID routeId;
    private UUID stopId;
    private String routeCode;
    private String stopName;
    private double lat;
    private double lon;
    private int sequence;

    /** Haversine distance in meters — used as A* admissible heuristic. */
    public double distanceTo(RouteStopNode other) {
        final int R = 6371000;
        double lat1 = Math.toRadians(this.lat);
        double lat2 = Math.toRadians(other.lat);
        double dLat = Math.toRadians(other.lat - this.lat);
        double dLon = Math.toRadians(other.lon - this.lon);
        double a = Math.sin(dLat/2) * Math.sin(dLat/2)
                + Math.cos(lat1) * Math.cos(lat2)
                * Math.sin(dLon/2) * Math.sin(dLon/2);
        return R * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1-a));
    }
}
