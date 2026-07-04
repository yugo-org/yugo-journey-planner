package com.yugo.routing.service;

import com.yugo.routing.config.RoutingProperties;
import com.yugo.routing.dto.response.StopPoint;
import com.yugo.routing.exception.NoRouteFoundException;
import com.yugo.routing.model.enums.EdgeType;
import com.yugo.routing.model.enums.EtaTier;
import com.yugo.routing.model.graph.RouteEdge;
import com.yugo.routing.model.graph.RouteStopNode;
import com.yugo.routing.model.journey.EtaResult;
import com.yugo.routing.model.journey.Journey;
import com.yugo.routing.model.journey.JourneyLeg;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jgrapht.Graph;
import org.jgrapht.GraphPath;
import org.jgrapht.alg.shortestpath.AStarShortestPath;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.Arrays;

@Service
@Slf4j
@RequiredArgsConstructor
public class JourneyPlannerService {

    private final GraphService graphService;
    private final EtaEstimatorService etaEstimator;
    private final FareCalculatorService fareCalculator;
    private final JourneyRankerService ranker;
    private final RoutingProperties props;

    public List<Journey> findJourneys(UUID originStopId, UUID destStopId,
                                      LocalDateTime departureTime, String userRole,
                                      com.yugo.routing.model.enums.RankPreference preference) {

        if (originStopId.equals(destStopId)) {
            throw new NoRouteFoundException("Origin and destination stops must be different");
        }

        Graph<RouteStopNode, RouteEdge> graph = graphService.getGraph();
        // Near-adjacent stops (same physical place fragmented into rows) count as one:
        // a route that reaches any of them reaches the requested stop.
        List<RouteStopNode> origins      = graphService.getNodesNearStop(originStopId);
        List<RouteStopNode> destinations = graphService.getNodesNearStop(destStopId);

        if (origins.isEmpty() || destinations.isEmpty()) {
            throw new NoRouteFoundException("Stop not found in graph");
        }

        // Destination centroid for A* heuristic
        double destLat = destinations.stream().mapToDouble(RouteStopNode::getLat).average().orElse(0);
        double destLon = destinations.stream().mapToDouble(RouteStopNode::getLon).average().orElse(0);
        RouteStopNode destCentroid = new RouteStopNode(null, destStopId, "", "", destLat, destLon, 0);

        // Capture config as local final vars — required for lambda capture
        final double defaultSpeedMs = props.getDefault().getSpeedKmh() / 3.6;

        List<List<RouteEdge>> rawPaths = new ArrayList<>();

        for (RouteStopNode origin : origins) {
            AStarShortestPath<RouteStopNode, RouteEdge> aStar =
                    new AStarShortestPath<>(graph,
                            // Admissible heuristic: straight-line distance / max speed
                            (node, ignored) -> node.distanceTo(destCentroid) / defaultSpeedMs
                    );

            for (RouteStopNode dest : destinations) {
                try {
                    GraphPath<RouteStopNode, RouteEdge> path = aStar.getPath(origin, dest);
                    if (path != null) rawPaths.add(path.getEdgeList());
                } catch (Exception e) {
                    log.warn("A* exception {} → {}: {}", origin.getStopName(), dest.getStopName(), e.getMessage(), e);
                }
            }
        }

        if (rawPaths.isEmpty()) {
            throw new NoRouteFoundException("No journey found between these stops");
        }

        // Popular stops map to many graph nodes, so the origin×destination loop yields
        // dozens of near-identical A* paths. buildJourney() runs an ML ETA lookup per
        // edge, so keep only the cheapest candidates (by static A* cost) before building —
        // bounds ML fan-out regardless of how many nodes a stop expands to.
        int candidateCap = Math.max(props.getMaxResults() * 3, 10);
        List<List<RouteEdge>> prunedPaths = rawPaths.stream()
                .sorted(Comparator.comparingDouble(
                        p -> p.stream().mapToDouble(RouteEdge::getBaseCostSeconds).sum()))
                .limit(candidateCap)
                .toList();

        // Multi-origin/-destination A* yields many paths that are the same ride sequence
        // (same buses, same board/alight stops) reached via different graph nodes.
        // Dedupe by leg content — Journey has no value-equality, so distinct() misses these.
        Map<String, Journey> bySignature = new LinkedHashMap<>();
        for (List<RouteEdge> path : prunedPaths) {
            Journey j = buildJourney(path, graph, departureTime, userRole);
            if (j.getNumTransfers() > props.getMaxTransfers()) {
                continue;
            }
            String sig = j.getLegs().stream()
                    .map(l -> l.getType() + ":" + l.getRouteId()
                            + ":" + l.getBoardStopId() + ">" + l.getAlightStopId())
                    .collect(Collectors.joining("|"));
            bySignature.putIfAbsent(sig, j);
        }
        List<Journey> journeys = new ArrayList<>(bySignature.values());

        if (journeys.isEmpty()) {
            throw new NoRouteFoundException("All paths exceed max transfers");
        }

        return ranker.rank(journeys, preference).stream()
                .limit(props.getMaxResults())
                .toList();
    }

    private Journey buildJourney(List<RouteEdge> edgePath,
                                 Graph<RouteStopNode, RouteEdge> graph,
                                 LocalDateTime departureTime, String userRole) {
        List<JourneyLeg> legs = new ArrayList<>();
        int totalTime    = 0;
        int totalFare    = 0;
        int numTransfers = 0;
        double totalWalk = 0;
        EtaTier worstTier = EtaTier.ML; // start at best, degrade as legs are processed

        for (RouteEdge edge : edgePath) {
            RouteStopNode from = graph.getEdgeSource(edge);
            RouteStopNode to   = graph.getEdgeTarget(edge);

            switch (edge.getType()) {
                case RIDE -> {
                    double distKm = from.distanceTo(to) / 1000.0;
                    EtaResult eta = etaEstimator.estimate(
                            from.getRouteId(), from.getStopId(), to.getStopId(), departureTime, distKm);

                    // Merge consecutive same-route RIDE legs into one (board at first, alight at last)
                    JourneyLeg last = legs.isEmpty() ? null : legs.get(legs.size() - 1);
                    if (last != null && last.getType() == EdgeType.RIDE
                            && from.getRouteId().equals(last.getRouteId())) {
                        int mergedFare = fareCalculator.calculate(
                                from.getRouteId(), last.getBoardStopId(), to.getStopId(), userRole);
                        totalFare += mergedFare - last.getFareNpr();
                        last.setAlightStopId(to.getStopId());
                        last.setAlightStopName(to.getStopName());
                        last.setEtaSeconds(last.getEtaSeconds() + eta.getSeconds());
                        last.setFareNpr(mergedFare);
                        last.setEtaTier(EtaResult.worstOf(last.getEtaTier(), eta.getTier()));
                        last.setEnd(new StopPoint(to.getStopId(), to.getStopName(), to.getLat(), to.getLon()));
                        if (last.getPath() != null) last.getPath().add(new double[]{to.getLat(), to.getLon()});
                    } else {
                        int fare = fareCalculator.calculate(
                                from.getRouteId(), from.getStopId(), to.getStopId(), userRole);
                        List<double[]> path = new ArrayList<>(Arrays.asList(
                                new double[]{from.getLat(), from.getLon()},
                                new double[]{to.getLat(), to.getLon()}
                        ));
                        legs.add(JourneyLeg.builder()
                                .type(EdgeType.RIDE)
                                .routeId(from.getRouteId())
                                .routeName(from.getRouteCode())
                                .operatorName(graphService.getOperatorName(from.getRouteId()))
                                .boardStopId(from.getStopId())
                                .boardStopName(from.getStopName())
                                .alightStopId(to.getStopId())
                                .alightStopName(to.getStopName())
                                .etaSeconds(eta.getSeconds())
                                .fareNpr(fare)
                                .etaTier(eta.getTier())
                                .start(new StopPoint(from.getStopId(), from.getStopName(), from.getLat(), from.getLon()))
                                .end(new StopPoint(to.getStopId(), to.getStopName(), to.getLat(), to.getLon()))
                                .path(path)
                                .build());
                        totalFare += fare;
                    }

                    totalTime += eta.getSeconds();
                    worstTier  = EtaResult.worstOf(worstTier, eta.getTier());
                }
                case TRANSFER -> {
                    int wait = props.getTransfer().getPenaltySeconds();
                    legs.add(JourneyLeg.builder().type(EdgeType.TRANSFER).waitSeconds(wait).build());
                    totalTime += wait;
                    numTransfers++;
                }
                case WALK -> {
                    int walkSec = (int) edge.getBaseCostSeconds();
                    double walkM = walkSec * props.getWalk().getSpeedMps();
                    legs.add(JourneyLeg.builder()
                            .type(EdgeType.WALK)
                            .walkSeconds(walkSec)
                            .walkMeters(walkM)
                            .build());
                    totalTime += walkSec;
                    totalWalk += walkM;
                }
            }
        }

        // Strip phantom TRANSFER legs at start or end (A* artifact from multi-origin runs)
        while (!legs.isEmpty() && legs.get(0).getType() == EdgeType.TRANSFER) {
            totalTime -= legs.get(0).getWaitSeconds();
            numTransfers--;
            legs.remove(0);
        }
        while (!legs.isEmpty() && legs.get(legs.size() - 1).getType() == EdgeType.TRANSFER) {
            totalTime -= legs.get(legs.size() - 1).getWaitSeconds();
            numTransfers--;
            legs.remove(legs.size() - 1);
        }

        return Journey.builder()
                .legs(legs)
                .totalTimeSeconds(totalTime)
                .totalFareNpr(totalFare)
                .numTransfers(numTransfers)
                .totalWalkMeters(totalWalk)
                .confidence(worstTier)
                .build();
    }
}
