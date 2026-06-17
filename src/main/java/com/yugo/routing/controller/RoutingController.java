package com.yugo.routing.controller;

import com.yugo.routing.dto.request.JourneyRequestDTO;
import com.yugo.routing.dto.response.JourneyResponseDTO;
import com.yugo.routing.model.journey.Journey;
import com.yugo.routing.service.GraphService;
import com.yugo.routing.service.JourneyPlannerService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/routing")
@RequiredArgsConstructor
@Slf4j
public class RoutingController {

    private final JourneyPlannerService plannerService;
    private final GraphService graphService;

    @PostMapping("/journeys")
    public ResponseEntity<JourneyResponseDTO> findJourneys(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestBody @Valid JourneyRequestDTO request) {

        if (!graphService.isReady()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(JourneyResponseDTO.error("Graph is still loading, retry in a moment"));
        }

        List<Journey> journeys = plannerService.findJourneys(
                request.getOriginStopId(),
                request.getDestinationStopId(),
                request.getDepartureTime(),
                request.getUserRole()
        );

        for (int i = 0; i < journeys.size(); i++) {
            journeys.get(i).setRank(i + 1);
        }

        return ResponseEntity.ok(JourneyResponseDTO.of(journeys));
    }

    /** Admin only — force graph rebuild after route changes in yugo-route. */
    @PostMapping("/admin/graph/rebuild")
    public ResponseEntity<String> rebuildGraph(
            @RequestHeader("X-User-Role") String role) {
        if (!"ADMIN".equals(role)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        graphService.rebuildGraph();
        return ResponseEntity.ok("Graph rebuild triggered");
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> health() {
        return ResponseEntity.ok(Map.of(
                "graphReady", graphService.isReady(),
                "status", graphService.isReady() ? "UP" : "STARTING"
        ));
    }
}
