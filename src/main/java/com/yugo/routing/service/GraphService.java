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

            // 2. Add nodes and RIDE edges
            for (var entry : byRoute.entrySet()) {
                List<RouteStopDetailDTO> stops = entry.getValue().stream()
                        .sorted(Comparator.comparingInt(RouteStopDetailDTO::getSequence))
                        .toList();

                List<RouteStopNode> nodes = new ArrayList<>();
                for (RouteStopDetailDTO rs : stops) {
                    RouteStopNode node = new RouteStopNode(
                            rs.getRouteId(), rs.getStopId(),
                            rs.getRouteCode(), rs.getStopName(),
                            rs.getLat(), rs.getLon(), rs.getSequence()
                    );
                    g.addVertex(node);
                    nodes.add(node);
                    index.computeIfAbsent(rs.getStopId(), k -> new ArrayList<>()).add(node);
                }

                for (int i = 0; i < nodes.size() - 1; i++) {
                    RouteStopDetailDTO next = stops.get(i + 1);
                    // Static cost estimate: distance / 15 km/h — guides A*, not final ETA
                    double staticCostSec = (next.getDistanceFromPrevKm() / 15.0) * 3600;
                    RouteEdge edge = new RouteEdge(EdgeType.RIDE, staticCostSec);
                    g.addEdge(nodes.get(i), nodes.get(i + 1), edge);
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

            this.graph    = g;
            this.stopToNodes = index;
            this.ready    = true;
            log.info("Graph built: {} nodes, {} edges", g.vertexSet().size(), g.edgeSet().size());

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

    public boolean isReady() { return ready; }
}
