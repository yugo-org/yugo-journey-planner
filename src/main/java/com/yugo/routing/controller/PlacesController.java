package com.yugo.routing.controller;

import com.yugo.routing.dto.response.PlaceDTO;
import com.yugo.routing.service.PlacesService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Place search / geocoding proxy for the apps. The Baato API key is held server-side and
 * never exposed to clients; falls back to OpenStreetMap Nominatim. Public (no auth) — the
 * gateway rate-limits it by client IP to protect the upstream quota.
 */
@RestController
@RequestMapping("/api/v1/places")
@RequiredArgsConstructor
@Tag(name = "Places", description = "Public place search / geocoding (Baato proxy with OSM fallback). "
        + "No authentication required. Typical flow: search → resolve the chosen placeId to coordinates.")
public class PlacesController {

    private final PlacesService placesService;

    @Operation(summary = "Search places (autocomplete)",
            description = "Returns place suggestions for a query. Baato results carry no coordinates — "
                    + "call /resolve with the chosen placeId to get lat/lon. OSM fallback results already "
                    + "include lat/lon.")
    @GetMapping("/search")
    public List<PlaceDTO> search(
            @Parameter(description = "Search text, e.g. 'Lagankhel'", example = "Lagankhel")
            @RequestParam("q") String query) {
        return query == null || query.isBlank() ? List.of() : placesService.search(query.trim());
    }

    @Operation(summary = "Resolve a place to coordinates",
            description = "Resolves a Baato placeId (from /search) to its name, address and lat/lon.")
    @GetMapping("/resolve")
    public ResponseEntity<PlaceDTO> resolve(
            @Parameter(description = "Baato placeId returned by /search", example = "322106")
            @RequestParam("placeId") long placeId) {
        PlaceDTO p = placesService.resolve(placeId);
        return p == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(p);
    }

    @Operation(summary = "Reverse geocode",
            description = "Returns the nearest named place for a coordinate (Baato, OSM fallback).")
    @GetMapping("/reverse")
    public PlaceDTO reverse(
            @Parameter(description = "Latitude", example = "27.6677") @RequestParam("lat") double lat,
            @Parameter(description = "Longitude", example = "85.3221") @RequestParam("lon") double lon) {
        return placesService.reverse(lat, lon);
    }

    @Operation(summary = "Walking path between two points",
            description = "Foot-routed polyline as [[lat,lon],...] for rendering a walk leg on the map. "
                    + "Baato foot routing (key server-side), OSRM foot fallback, straight line as last resort.")
    @GetMapping("/walk")
    public List<double[]> walk(
            @Parameter(description = "From latitude") @RequestParam("fromLat") double fromLat,
            @Parameter(description = "From longitude") @RequestParam("fromLon") double fromLon,
            @Parameter(description = "To latitude") @RequestParam("toLat") double toLat,
            @Parameter(description = "To longitude") @RequestParam("toLon") double toLon) {
        return placesService.walkPath(fromLat, fromLon, toLat, toLon);
    }
}
