package com.yugo.routing.controller;

import com.yugo.routing.dto.request.JourneyRequestDTO;
import com.yugo.routing.dto.response.JourneyResponseDTO;
import com.yugo.routing.model.enums.RankPreference;
import com.yugo.routing.model.journey.Journey;
import com.yugo.routing.service.GraphService;
import com.yugo.routing.service.JourneyPlannerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.parameters.RequestBody;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@Tag(name = "Journey Planning", description = "Public journey planner and admin graph management.")
public class RoutingController {

    private final JourneyPlannerService plannerService;
    private final GraphService graphService;

    @PostMapping("/journeys")
    @Operation(
        summary = "Plan a journey",
        description = """
            Find bus routes between two stops. Returns up to 5 ranked journey options, \
            each broken down by leg (RIDE / TRANSFER / WALK) with per-leg ETA and fare, \
            plus journey-level totals.

            **preference** controls ranking order:
            - `FASTEST` *(default)* — minimise total travel time
            - `CHEAPEST` — minimise total fare
            - `FEWEST_TRANSFERS` — minimise number of bus changes
            - `BALANCED` — normalised composite score across time, fare, and transfers

            **userRole** controls fare discounts: STUDENT / ELDERLY → 45% off, DISABLED → free.
            """,
        security = @SecurityRequirement(name = "bearerAuth"),
        requestBody = @RequestBody(
            required = true,
            content = @Content(
                mediaType = "application/json",
                schema = @Schema(implementation = JourneyRequestDTO.class),
                examples = {
                    @ExampleObject(name = "Fastest (default)",
                        value = """
                            {
                              "originStopId": "6963da92-6697-4b60-879b-f2dd365df10e",
                              "destinationStopId": "721b5016-fa36-4841-8c84-54cc4398d247",
                              "departureTime": "2026-06-21T11:00:00",
                              "userRole": "REGULAR",
                              "preference": "FASTEST"
                            }"""),
                    @ExampleObject(name = "Cheapest",
                        value = """
                            {
                              "originStopId": "6963da92-6697-4b60-879b-f2dd365df10e",
                              "destinationStopId": "721b5016-fa36-4841-8c84-54cc4398d247",
                              "departureTime": "2026-06-21T11:00:00",
                              "userRole": "REGULAR",
                              "preference": "CHEAPEST"
                            }"""),
                    @ExampleObject(name = "Fewest transfers",
                        value = """
                            {
                              "originStopId": "6963da92-6697-4b60-879b-f2dd365df10e",
                              "destinationStopId": "721b5016-fa36-4841-8c84-54cc4398d247",
                              "departureTime": "2026-06-21T11:00:00",
                              "userRole": "REGULAR",
                              "preference": "FEWEST_TRANSFERS"
                            }"""),
                    @ExampleObject(name = "Student — balanced",
                        value = """
                            {
                              "originStopId": "6963da92-6697-4b60-879b-f2dd365df10e",
                              "destinationStopId": "721b5016-fa36-4841-8c84-54cc4398d247",
                              "departureTime": "2026-06-21T11:00:00",
                              "userRole": "STUDENT",
                              "preference": "BALANCED"
                            }""")
                }
            )
        ),
        responses = {
            @ApiResponse(responseCode = "200", description = "Journey options ranked by preference"),
            @ApiResponse(responseCode = "404", description = "No route found between these stops"),
            @ApiResponse(responseCode = "503", description = "Graph still loading — retry shortly")
        }
    )
    public ResponseEntity<JourneyResponseDTO> findJourneys(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @org.springframework.web.bind.annotation.RequestBody @Valid JourneyRequestDTO request) {

        if (!graphService.isReady()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(JourneyResponseDTO.error("Graph is still loading, retry in a moment"));
        }

        RankPreference preference = request.getPreference() != null
                ? request.getPreference()
                : RankPreference.FASTEST;

        List<Journey> journeys = plannerService.findJourneys(
                request.getOriginStopId(),
                request.getDestinationStopId(),
                request.getDepartureTime(),
                request.getUserRole(),
                preference
        );

        for (int i = 0; i < journeys.size(); i++) {
            journeys.get(i).setRank(i + 1);
        }

        return ResponseEntity.ok(JourneyResponseDTO.of(journeys, preference));
    }

    @PostMapping("/admin/graph/rebuild")
    @Operation(
        summary = "Rebuild route graph",
        description = "Forces a full rebuild of the in-memory routing graph from yugo-route data. Call after adding or modifying routes/stops. ADMIN only.",
        security = @SecurityRequirement(name = "bearerAuth")
    )
    public ResponseEntity<String> rebuildGraph(
            @RequestHeader("X-User-Role") String role) {
        if (!"ADMIN".equals(role)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        graphService.rebuildGraph();
        return ResponseEntity.ok("Graph rebuild triggered");
    }

    @GetMapping("/health")
    @Operation(hidden = true)
    public ResponseEntity<Map<String, Object>> health() {
        return ResponseEntity.ok(Map.of(
                "graphReady", graphService.isReady(),
                "status", graphService.isReady() ? "UP" : "STARTING"
        ));
    }
}
