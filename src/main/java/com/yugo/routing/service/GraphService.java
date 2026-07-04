package com.yugo.routing.service;

import com.yugo.routing.client.RouteServiceClient;
import com.yugo.routing.dto.feign.RouteStopDetailDTO;
import com.yugo.routing.model.StopWalkTransfer;
import com.yugo.routing.model.enums.EdgeType;
import com.yugo.routing.model.graph.RouteEdge;
import com.yugo.routing.model.graph.RouteStopNode;
import com.yugo.routing.exception.GraphNotReadyException;
import com.yugo.routing.repository.StopWalkTransferRepository;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jgrapht.graph.DefaultDirectedWeightedGraph;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
@EnableScheduling
public class GraphService {

    private final RouteServiceClient routeClient;
    private final StopWalkTransferRepository walkRepo;

    private volatile DefaultDirectedWeightedGraph<RouteStopNode, RouteEdge> graph;
    private volatile Map<UUID, List<RouteStopNode>> stopToNodes;
    // stopId → nearby stopIds (incl self). Data providers fragment one physical place into
    // several stops (e.g. RNAC / Sundhara 68m apart); grouping them lets origin/destination
    // lookups treat them as the same place, so a single route that reaches either counts.
    private volatile Map<UUID, List<UUID>> nearbyStops;
    // routeId → operating org name (e.g. "Sajha Yatayat"), for display in journey legs
    private volatile Map<UUID, String> routeOperator;
    // stopId → [lat, lon] for every stop in the graph — used to snap a raw point to stops
    private volatile Map<UUID, double[]> stopCoords;
    private static final double SAME_PLACE_METERS = 75.0;
    private volatile boolean ready = false;

    @PostConstruct
    public void buildGraph() {
        log.info("Building route graph...");
        try {
            DefaultDirectedWeightedGraph<RouteStopNode, RouteEdge> g =
                    new DefaultDirectedWeightedGraph<>(RouteEdge.class);
            Map<UUID, List<RouteStopNode>> index = new HashMap<>();

            // 1. Load all route-stop pairs, group by route, sort by sequence
            List<RouteStopDetailDTO> routeStops = routeClient.getAllRouteStops();
            Map<UUID, List<RouteStopDetailDTO>> byRoute = routeStops.stream()
                    .collect(Collectors.groupingBy(RouteStopDetailDTO::getRouteId));

            Map<UUID, String> operators = new HashMap<>();
            for (RouteStopDetailDTO rs : routeStops) {
                if (rs.getOperatorName() != null) {
                    operators.putIfAbsent(rs.getRouteId(), rs.getOperatorName());
                }
            }

            // 2. Add nodes and RIDE edges
            for (var entry : byRoute.entrySet()) {
                List<RouteStopDetailDTO> stops = entry.getValue().stream()
                        .sorted(Comparator.comparingInt(rs -> rs.getSequence() != null ? rs.getSequence() : 0))
                        .toList();

                List<RouteStopNode> nodes = new ArrayList<>();
                for (RouteStopDetailDTO rs : stops) {
                    RouteStopNode node = new RouteStopNode(
                            rs.getRouteId(), rs.getStopId(),
                            rs.getRouteCode(), rs.getStopName(),
                            rs.getLatitude(), rs.getLongitude(), rs.getSequence()
                    );
                    g.addVertex(node);
                    nodes.add(node);
                    index.computeIfAbsent(rs.getStopId(), k -> new ArrayList<>()).add(node);
                }

                for (int i = 0; i < nodes.size() - 1; i++) {
                    RouteStopNode from = nodes.get(i);
                    RouteStopNode to   = nodes.get(i + 1);
                    // Use haversine stop-to-stop distance — avoids negative values from non-monotonic road distances
                    double distKm = haversineKm(from.getLat(), from.getLon(), to.getLat(), to.getLon());
                    double staticCostSec = (distKm / 15.0) * 3600;
                    RouteEdge edge = new RouteEdge(EdgeType.RIDE, staticCostSec);
                    g.addEdge(from, to, edge);
                    g.setEdgeWeight(edge, staticCostSec);
                }
            }

            // 3. TRANSFER edges — same physical stop, different routes
            for (List<RouteStopNode> nodesAtStop : index.values()) {
                for (RouteStopNode from : nodesAtStop) {
                    for (RouteStopNode to : nodesAtStop) {
                        if (!from.getRouteId().equals(to.getRouteId())) {
                            RouteEdge edge = new RouteEdge(EdgeType.TRANSFER, 300);
                            g.addEdge(from, to, edge);
                            g.setEdgeWeight(edge, 300);
                        }
                    }
                }
            }

            // 4. WALK edges — from yugo_routing.stop_walk_transfers (local DB, admin-populated)
            List<StopWalkTransfer> walks = walkRepo.findAll();
            for (StopWalkTransfer walk : walks) {
                List<RouteStopNode> fromNodes = index.getOrDefault(walk.getFromStopId(), List.of());
                List<RouteStopNode> toNodes   = index.getOrDefault(walk.getToStopId(), List.of());
                for (RouteStopNode from : fromNodes) {
                    for (RouteStopNode to : toNodes) {
                        double cost = walk.getWalkTimeSec() * 1.5; // walk penalty
                        RouteEdge edge = new RouteEdge(EdgeType.WALK, walk.getWalkTimeSec());
                        g.addEdge(from, to, edge);
                        g.setEdgeWeight(edge, cost);
                    }
                }
            }

            // 5. Proximity index — group stops within SAME_PLACE_METERS as one place.
            Map<UUID, double[]> stopCoord = new HashMap<>();
            for (var e : index.entrySet()) {
                RouteStopNode n = e.getValue().get(0);
                stopCoord.put(e.getKey(), new double[]{n.getLat(), n.getLon()});
            }
            Map<UUID, List<UUID>> nearby = new HashMap<>();
            List<UUID> ids = new ArrayList<>(stopCoord.keySet());
            for (UUID id : ids) {
                nearby.computeIfAbsent(id, k -> new ArrayList<>()).add(id);
            }
            for (int i = 0; i < ids.size(); i++) {
                double[] ca = stopCoord.get(ids.get(i));
                for (int j = i + 1; j < ids.size(); j++) {
                    double[] cb = stopCoord.get(ids.get(j));
                    if (haversineKm(ca[0], ca[1], cb[0], cb[1]) * 1000.0 <= SAME_PLACE_METERS) {
                        nearby.get(ids.get(i)).add(ids.get(j));
                        nearby.get(ids.get(j)).add(ids.get(i));
                    }
                }
            }

            this.graph    = g;
            this.stopToNodes = index;
            this.nearbyStops = nearby;
            this.routeOperator = operators;
            this.stopCoords = stopCoord;
            this.ready    = true;
            long grouped = nearby.values().stream().filter(l -> l.size() > 1).count();
            log.info("Graph built: {} nodes, {} edges ({} stops share a place)",
                    g.vertexSet().size(), g.edgeSet().size(), grouped);

            // Debug: count edges by type
            long rideEdges = g.edgeSet().stream().filter(e -> e.getType() == com.yugo.routing.model.enums.EdgeType.RIDE).count();
            long transferEdges = g.edgeSet().stream().filter(e -> e.getType() == com.yugo.routing.model.enums.EdgeType.TRANSFER).count();
            log.info("  RIDE edges: {}, TRANSFER edges: {}", rideEdges, transferEdges);

        } catch (Exception e) {
            log.error("Graph build failed: {}", e.getMessage(), e);
            this.ready = false;
        }
    }

    public synchronized void rebuildGraph() {
        log.info("Rebuilding graph on demand...");
        ready = false;
        buildGraph();
    }

    @Scheduled(fixedDelay = 30_000)
    public void retryIfNotReady() {
        if (!ready) {
            log.info("Graph not ready — retrying build (yugo-route may not have been in Eureka at startup)");
            buildGraph();
        }
    }

    public DefaultDirectedWeightedGraph<RouteStopNode, RouteEdge> getGraph() {
        if (!ready) throw new GraphNotReadyException("Graph is not ready yet");
        return graph;
    }

    public List<RouteStopNode> getNodesForStop(UUID stopId) {
        return stopToNodes.getOrDefault(stopId, List.of());
    }

    /** Operating org name for a route (e.g. "Sajha Yatayat"), or null if unknown. */
    public String getOperatorName(UUID routeId) {
        return routeOperator == null ? null : routeOperator.get(routeId);
    }

    /** A stop plus its straight-line distance in metres from a query point. */
    public record NearStop(UUID stopId, double meters) {}

    /**
     * Stops within {@code radiusM} of a point, nearest first, capped at {@code limit}.
     * Used to snap a raw lat/lon to real boarding/alighting stops.
     */
    public List<NearStop> nearestStops(double lat, double lon, double radiusM, int limit) {
        if (stopCoords == null) return List.of();
        List<NearStop> near = new ArrayList<>();
        for (var e : stopCoords.entrySet()) {
            double[] c = e.getValue();
            double d = haversineKm(lat, lon, c[0], c[1]) * 1000.0;
            if (d <= radiusM) near.add(new NearStop(e.getKey(), d));
        }
        near.sort(Comparator.comparingDouble(NearStop::meters));
        return near.size() > limit ? near.subList(0, limit) : near;
    }

    /**
     * Nodes for this stop AND every stop within {@link #SAME_PLACE_METERS} — used for
     * origin/destination lookup so fragmented-but-adjacent stops count as one place.
     */
    public List<RouteStopNode> getNodesNearStop(UUID stopId) {
        List<UUID> group = nearbyStops.getOrDefault(stopId, List.of(stopId));
        List<RouteStopNode> out = new ArrayList<>();
        for (UUID id : group) {
            out.addAll(stopToNodes.getOrDefault(id, List.of()));
        }
        return out;
    }

    public boolean isReady() { return ready; }

    private static double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        final double R = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat/2) * Math.sin(dLat/2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon/2) * Math.sin(dLon/2);
        return R * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
