package com.yugo.routing.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugo.routing.client.RouteServiceClient;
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
    private final PlacesService placesService;
    private final RouteServiceClient routeServiceClient;
    private static final ObjectMapper JSON = new ObjectMapper();

    // How far a raw point may be from the stop it snaps to.
    private static final double ACCESS_RADIUS_M = 1500;   // origin → nearest boarding stop
    private static final double EGRESS_RADIUS_M = 800;    // destination → nearby alighting stops
    private static final int    DEST_CANDIDATES = 4;      // alighting stops to try
    private static final double WALK_SPEED_MPS  = 1.4;    // ~5 km/h

    /**
     * Plan between two raw points. Origin snaps to its single nearest stop (board there,
     * no access walk, per product design); destination snaps to several nearby stops and
     * each result gets a walking leg from the alighting stop to the actual destination.
     * Either end may instead be given as a stop UUID.
     */
    public List<Journey> planFromPoints(UUID originStopId, Double oLat, Double oLon,
                                        UUID destStopId, Double dLat, Double dLon,
                                        LocalDateTime departureTime, String userRole,
                                        com.yugo.routing.model.enums.RankPreference preference) {
        // Origin → the nearest stop. Prefer a stop within ACCESS_RADIUS_M (board there directly);
        // if none is that close, still snap to the absolute nearest stop and add an access walk leg.
        // A stop existing in /nearest must never be un-routable here.
        UUID originStop = originStopId;
        double originMeters = 0;
        if (originStop == null) {
            if (oLat == null || oLon == null) {
                throw new NoRouteFoundException("Origin stop or coordinates required");
            }
            List<GraphService.NearStop> near = graphService.nearestStops(oLat, oLon, ACCESS_RADIUS_M, 1);
            if (near.isEmpty()) near = graphService.nearestStops(oLat, oLon, Double.MAX_VALUE, 1);
            if (near.isEmpty()) throw new NoRouteFoundException("No bus stops available");
            originStop = near.get(0).stopId();
            originMeters = near.get(0).meters();
        }

        // Destination → several nearby stops; the last leg walks from the stop to the point.
        // Fall back to the absolute nearest stops when none sit inside EGRESS_RADIUS_M so a far
        // destination still routes (with a longer egress walk) instead of failing.
        List<GraphService.NearStop> destStops;
        if (destStopId != null) {
            destStops = List.of(new GraphService.NearStop(destStopId, 0));
        } else {
            if (dLat == null || dLon == null) {
                throw new NoRouteFoundException("Destination stop or coordinates required");
            }
            destStops = graphService.nearestStops(dLat, dLon, EGRESS_RADIUS_M, DEST_CANDIDATES);
            if (destStops.isEmpty()) destStops = graphService.nearestStops(dLat, dLon, Double.MAX_VALUE, DEST_CANDIDATES);
            if (destStops.isEmpty()) throw new NoRouteFoundException("No bus stops available");
        }

        List<Journey> all = new ArrayList<>();
        for (GraphService.NearStop dc : destStops) {
            if (originStop.equals(dc.stopId())) continue;
            List<Journey> js = candidateJourneys(originStop, dc.stopId(), departureTime, userRole);
            for (Journey j : js) {
                if (oLat != null && oLon != null && originMeters > 50) {
                    prependAccessWalk(j, originMeters, oLat, oLon);
                }
                if (dLat != null && dLon != null && dc.meters() > 50) {
                    appendEgressWalk(j, dc.stopId(), dc.meters(), dLat, dLon);
                }
            }
            all.addAll(js);
        }
        if (all.isEmpty()) {
            throw new NoRouteFoundException("No journey found between these points");
        }

        // Dedupe across destination candidates by leg signature, then rank + limit once.
        Map<String, Journey> uniq = new LinkedHashMap<>();
        for (Journey j : all) {
            String sig = j.getLegs().stream()
                    .map(l -> l.getType() + ":" + l.getRouteId()
                            + ":" + l.getBoardStopId() + ">" + l.getAlightStopId())
                    .collect(Collectors.joining("|"));
            uniq.putIfAbsent(sig, j);
        }
        List<Journey> result = ranker.rank(new ArrayList<>(uniq.values()), preference).stream()
                .limit(props.getMaxResults())
                .toList();
        enrichWalkPaths(result);
        enrichRidePaths(result);
        return result;
    }

    /**
     * Replace the straight-line fallback geometry on walk legs with real foot-routed paths.
     * Only the final (few) results are enriched, in parallel, so the response carries a proper
     * walking path for the map without slowing the A* search.
     */
    private void enrichWalkPaths(List<Journey> journeys) {
        List<JourneyLeg> walks = journeys.stream()
                .flatMap(j -> j.getLegs().stream())
                .filter(l -> l.getType() == EdgeType.WALK && l.getStart() != null && l.getEnd() != null
                        && (l.getPath() == null || l.getPath().size() < 3))
                .toList();
        walks.parallelStream().forEach(l -> {
            try {
                List<double[]> pts = placesService.walkPath(
                        l.getStart().getLat(), l.getStart().getLon(),
                        l.getEnd().getLat(), l.getEnd().getLon());
                if (pts.size() >= 2) l.setPath(pts);
            } catch (Exception e) {
                log.warn("Walk-path enrich failed: {}", e.getMessage());
            }
        });
    }

    /**
     * Replace the straight board→alight line on RIDE legs with the route's real road
     * geometry, sliced between the two stops. Without this the map draws a straight
     * line across the city instead of following the road.
     */
    private void enrichRidePaths(List<Journey> journeys) {
        List<JourneyLeg> rides = journeys.stream()
                .flatMap(j -> j.getLegs().stream())
                .filter(l -> l.getType() == EdgeType.RIDE && l.getRouteId() != null
                        && l.getStart() != null && l.getEnd() != null
                        && (l.getPath() == null || l.getPath().size() < 3))
                .toList();
        if (rides.isEmpty()) return;

        // One fetch per distinct route, shared by all legs on it.
        Map<UUID, List<double[]>> geometryByRoute = new java.util.concurrent.ConcurrentHashMap<>();
        rides.stream().map(JourneyLeg::getRouteId).distinct().parallel().forEach(routeId -> {
            try {
                var dto = routeServiceClient.getRoute(routeId);
                List<double[]> pts = parseLineString(dto == null ? null : dto.getPath());
                if (!pts.isEmpty()) geometryByRoute.put(routeId, pts);
            } catch (Exception e) {
                log.warn("Route geometry fetch failed for {}: {}", routeId, e.getMessage());
            }
        });

        for (JourneyLeg l : rides) {
            List<double[]> full = geometryByRoute.get(l.getRouteId());
            if (full == null || full.size() < 2) continue;
            List<double[]> slice = sliceBetween(full,
                    l.getStart().getLat(), l.getStart().getLon(),
                    l.getEnd().getLat(), l.getEnd().getLon());
            if (slice.size() >= 2) l.setPath(slice);
        }
    }

    /** GeoJSON LineString ({"coordinates":[[lon,lat],...]}) → [[lat,lon],...]. */
    private static List<double[]> parseLineString(String geojson) {
        if (geojson == null || geojson.isBlank()) return List.of();
        try {
            JsonNode coords = JSON.readTree(geojson).path("coordinates");
            if (!coords.isArray()) return List.of();
            List<double[]> pts = new ArrayList<>(coords.size());
            for (JsonNode c : coords) {
                if (c.isArray() && c.size() >= 2) {
                    pts.add(new double[]{c.get(1).asDouble(), c.get(0).asDouble()});
                }
            }
            return pts;
        } catch (Exception e) {
            return List.of();
        }
    }

    /** The portion of a route geometry between the points nearest to board and alight. */
    private static List<double[]> sliceBetween(List<double[]> pts,
                                               double fromLat, double fromLon,
                                               double toLat, double toLon) {
        int i = nearestIndex(pts, fromLat, fromLon);
        int j = nearestIndex(pts, toLat, toLon);
        if (i == j) return List.of();
        List<double[]> slice = i < j
                ? new ArrayList<>(pts.subList(i, j + 1))
                : new ArrayList<>(pts.subList(j, i + 1));
        // Travelling against the stored direction — reverse so it runs board → alight.
        if (i > j) java.util.Collections.reverse(slice);
        return slice;
    }

    private static int nearestIndex(List<double[]> pts, double lat, double lon) {
        int best = 0;
        double bestD = Double.MAX_VALUE;
        for (int k = 0; k < pts.size(); k++) {
            double dLat = pts.get(k)[0] - lat;
            double dLon = pts.get(k)[1] - lon;
            double d = dLat * dLat + dLon * dLon;   // squared degrees is enough to compare
            if (d < bestD) { bestD = d; best = k; }
        }
        return best;
    }

    /** Append a walk leg from the alighting stop to the real destination point. */
    private void appendEgressWalk(Journey j, UUID stopId, double meters, double dLat, double dLon) {
        int secs = (int) Math.round(meters / WALK_SPEED_MPS);
        JourneyLeg last = j.getLegs().get(j.getLegs().size() - 1);
        StopPoint from = last.getEnd();
        StopPoint to = new StopPoint(null, "Destination", dLat, dLon);
        j.getLegs().add(JourneyLeg.builder()
                .type(EdgeType.WALK)
                .boardStopId(stopId)
                .boardStopName(last.getAlightStopName())
                .start(from)
                .end(to)
                .path(straightPath(from, to))
                .walkMeters(meters)
                .walkSeconds(secs)
                .etaSeconds(secs)
                .build());
        j.setTotalWalkMeters(j.getTotalWalkMeters() + meters);
        j.setTotalTimeSeconds(j.getTotalTimeSeconds() + secs);
    }

    /** Prepend a walk leg from the real origin point to the boarding stop (far origins). */
    private void prependAccessWalk(Journey j, double meters, double oLat, double oLon) {
        int secs = (int) Math.round(meters / WALK_SPEED_MPS);
        JourneyLeg first = j.getLegs().get(0);
        StopPoint from = new StopPoint(null, "Origin", oLat, oLon);
        StopPoint to = first.getStart();
        j.getLegs().add(0, JourneyLeg.builder()
                .type(EdgeType.WALK)
                .boardStopName("Origin")
                .alightStopId(first.getBoardStopId())
                .alightStopName(first.getBoardStopName())
                .start(from)
                .end(to)
                .path(straightPath(from, to))
                .walkMeters(meters)
                .walkSeconds(secs)
                .etaSeconds(secs)
                .build());
        j.setTotalWalkMeters(j.getTotalWalkMeters() + meters);
        j.setTotalTimeSeconds(j.getTotalTimeSeconds() + secs);
    }

    /** Straight [[lat,lon],[lat,lon]] fallback geometry; the app fetches a real foot path for display. */
    private List<double[]> straightPath(StopPoint from, StopPoint to) {
        List<double[]> p = new ArrayList<>(2);
        if (from != null) p.add(new double[]{from.getLat(), from.getLon()});
        if (to != null) p.add(new double[]{to.getLat(), to.getLon()});
        return p;
    }

    public List<Journey> findJourneys(UUID originStopId, UUID destStopId,
                                      LocalDateTime departureTime, String userRole,
                                      com.yugo.routing.model.enums.RankPreference preference) {

        if (originStopId.equals(destStopId)) {
            throw new NoRouteFoundException("Origin and destination stops must be different");
        }
        List<Journey> journeys = candidateJourneys(originStopId, destStopId, departureTime, userRole);
        if (journeys.isEmpty()) {
            throw new NoRouteFoundException("No journey found between these stops");
        }
        List<Journey> result = ranker.rank(journeys, preference).stream()
                .limit(props.getMaxResults())
                .toList();
        enrichWalkPaths(result);
        enrichRidePaths(result);
        return result;
    }

    /** Build deduped journey candidates for one stop pair (no ranking/limit). */
    private List<Journey> candidateJourneys(UUID originStopId, UUID destStopId,
                                            LocalDateTime departureTime, String userRole) {
        if (originStopId.equals(destStopId)) {
            return List.of();
        }

        Graph<RouteStopNode, RouteEdge> graph = graphService.getGraph();
        // Near-adjacent stops (same physical place fragmented into rows) count as one:
        // a route that reaches any of them reaches the requested stop.
        List<RouteStopNode> origins      = graphService.getNodesNearStop(originStopId);
        List<RouteStopNode> destinations = graphService.getNodesNearStop(destStopId);

        if (origins.isEmpty() || destinations.isEmpty()) {
            return List.of();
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
            return List.of();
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
        return new ArrayList<>(bySignature.values());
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
