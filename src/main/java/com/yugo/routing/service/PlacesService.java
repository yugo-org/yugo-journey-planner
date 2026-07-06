package com.yugo.routing.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugo.routing.dto.response.PlaceDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;

/**
 * Place search / geocoding proxy. The Baato key lives here (server-side, from env) and is
 * never exposed to clients — apps call our endpoint, we call Baato. Falls back to OpenStreetMap
 * Nominatim when Baato is unset, errors, or returns nothing (so the feature degrades, not breaks).
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class PlacesService {

    private final ObjectMapper mapper;

    private final RestClient http = RestClient.builder()
            .requestInterceptor((req, body, ex) -> {
                // Nominatim's usage policy requires a descriptive User-Agent.
                req.getHeaders().add("User-Agent", "yugo-transit/1.0 (support@yugoo.online)");
                return ex.execute(req, body);
            })
            .build();

    @Value("${yugo.baato.key:}")
    private String baatoKey;

    @Value("${yugo.baato.base-url:https://api.baato.io/api/v1}")
    private String baatoBase;

    @Value("${yugo.nominatim.base-url:https://nominatim.openstreetmap.org}")
    private String nominatimBase;

    // OSRM public foot-routing profile (fallback when Baato foot is unavailable).
    @Value("${yugo.osrm.foot-base-url:https://routing.openstreetmap.de/routed-foot}")
    private String osrmFootBase;

    private boolean baatoEnabled() {
        return baatoKey != null && !baatoKey.isBlank();
    }

    // RestClient has no JsonNode converter by default, so fetch text and parse it ourselves.
    private JsonNode fetch(String uriTemplate, Object... uriVars) throws Exception {
        String body = http.get().uri(uriTemplate, uriVars).retrieve().body(String.class);
        return body == null ? null : mapper.readTree(body);
    }

    /** Autocomplete suggestions. Baato items carry no coords — resolve() fills them on select. */
    public List<PlaceDTO> search(String query) {
        if (baatoEnabled()) {
            try {
                JsonNode root = fetch(baatoBase + "/search?key={k}&q={q}", baatoKey, query);
                List<PlaceDTO> out = new ArrayList<>();
                if (root != null && root.has("data")) {
                    for (JsonNode n : root.get("data")) {
                        JsonNode c = n.get("centroid");
                        Double lat = c != null && c.hasNonNull("lat") ? c.get("lat").asDouble() : null;
                        Double lon = c != null && c.hasNonNull("lon") ? c.get("lon").asDouble() : null;
                        out.add(new PlaceDTO(n.path("placeId").asLong(), n.path("name").asText(),
                                n.path("address").asText(null), lat, lon));
                    }
                }
                if (!out.isEmpty()) return out;
            } catch (Exception e) {
                log.warn("Baato search failed, falling back to OSM: {}", e.getMessage());
            }
        }
        return nominatimSearch(query);
    }

    /** Resolve a Baato placeId to coordinates (called when the user picks a suggestion). */
    public PlaceDTO resolve(long placeId) {
        if (baatoEnabled()) {
            try {
                JsonNode root = fetch(baatoBase + "/places?key={k}&placeId={id}", baatoKey, placeId);
                if (root != null && root.has("data") && root.get("data").size() > 0) {
                    JsonNode n = root.get("data").get(0);
                    JsonNode c = n.get("centroid");
                    if (c != null) {
                        return new PlaceDTO(placeId, n.path("name").asText(), n.path("address").asText(null),
                                c.path("lat").asDouble(), c.path("lon").asDouble());
                    }
                }
            } catch (Exception e) {
                log.warn("Baato resolve failed: {}", e.getMessage());
            }
        }
        return null;
    }

    /** Reverse geocode a point to a place name. */
    public PlaceDTO reverse(double lat, double lon) {
        if (baatoEnabled()) {
            try {
                JsonNode root = fetch(baatoBase + "/reverse?key={k}&lat={lat}&lon={lon}", baatoKey, lat, lon);
                if (root != null && root.has("data") && root.get("data").size() > 0) {
                    JsonNode n = root.get("data").get(0);
                    JsonNode c = n.get("centroid");
                    return new PlaceDTO(n.path("placeId").asLong(), n.path("name").asText(),
                            n.path("address").asText(null),
                            c != null ? c.path("lat").asDouble() : lat,
                            c != null ? c.path("lon").asDouble() : lon);
                }
            } catch (Exception e) {
                log.warn("Baato reverse failed, falling back to OSM: {}", e.getMessage());
            }
        }
        return nominatimReverse(lat, lon);
    }

    // ── Walking path (foot routing) ───────────────────────────────────────
    /**
     * Foot-routed polyline as [[lat,lon],...] for a walk leg. Baato foot routing first
     * (Valhalla-based, encoded polyline precision 6), OSRM foot profile as fallback, and a
     * straight two-point line as the last resort so the app always has something to draw.
     */
    public List<double[]> walkPath(double fromLat, double fromLon, double toLat, double toLon) {
        if (baatoEnabled()) {
            try {
                // Baato points are lat,lon; a foot route returns an encoded polyline in data[0].
                JsonNode root = fetch(baatoBase + "/directions?key={k}&mode=foot&alternatives=false"
                        + "&points={p1}&points={p2}", baatoKey,
                        fromLat + "," + fromLon, toLat + "," + toLon);
                if (root != null && root.has("data") && root.get("data").size() > 0) {
                    JsonNode d = root.get("data").get(0);
                    String enc = d.path("encoded_polyline").asText(d.path("encodedPolyline").asText(null));
                    List<double[]> pts = enc != null ? decodePolyline(enc, 1e6) : List.of();
                    if (pts.size() >= 2) return pts;
                }
            } catch (Exception e) {
                log.warn("Baato foot routing failed, falling back to OSRM: {}", e.getMessage());
            }
        }
        List<double[]> osrm = osrmFoot(fromLat, fromLon, toLat, toLon);
        if (osrm.size() >= 2) return osrm;
        return List.of(new double[]{fromLat, fromLon}, new double[]{toLat, toLon});
    }

    private List<double[]> osrmFoot(double fromLat, double fromLon, double toLat, double toLon) {
        try {
            // OSRM takes lon,lat and returns GeoJSON coordinates as [lon,lat].
            JsonNode root = fetch(osrmFootBase + "/route/v1/foot/{a};{b}?overview=full&geometries=geojson",
                    fromLon + "," + fromLat, toLon + "," + toLat);
            if (root != null && root.has("routes") && root.get("routes").size() > 0) {
                JsonNode coords = root.get("routes").get(0).path("geometry").path("coordinates");
                List<double[]> out = new ArrayList<>();
                if (coords.isArray()) {
                    for (JsonNode c : coords) {
                        out.add(new double[]{c.get(1).asDouble(), c.get(0).asDouble()}); // → [lat,lon]
                    }
                }
                return out;
            }
        } catch (Exception e) {
            log.warn("OSRM foot routing failed: {}", e.getMessage());
        }
        return List.of();
    }

    /** Decode a Google/Valhalla encoded polyline to [[lat,lon],...]. factor 1e5 (Google) or 1e6 (Valhalla). */
    private List<double[]> decodePolyline(String encoded, double factor) {
        List<double[]> path = new ArrayList<>();
        int index = 0, lat = 0, lon = 0;
        int len = encoded.length();
        while (index < len) {
            int result = 1, shift = 0, b;
            do { b = encoded.charAt(index++) - 63 - 1; result += b << shift; shift += 5; } while (b >= 0x1f && index < len);
            lat += (result & 1) != 0 ? ~(result >> 1) : (result >> 1);
            result = 1; shift = 0;
            do { b = encoded.charAt(index++) - 63 - 1; result += b << shift; shift += 5; } while (b >= 0x1f && index < len);
            lon += (result & 1) != 0 ? ~(result >> 1) : (result >> 1);
            path.add(new double[]{lat / factor, lon / factor});
        }
        return path;
    }

    // ── OpenStreetMap Nominatim fallback ──────────────────────────────────
    private List<PlaceDTO> nominatimSearch(String query) {
        try {
            JsonNode arr = fetch(nominatimBase
                    + "/search?q={q}&format=json&limit=6&countrycodes=np&addressdetails=1", query);
            List<PlaceDTO> out = new ArrayList<>();
            if (arr != null && arr.isArray()) {
                for (JsonNode n : arr) {
                    String display = n.path("display_name").asText("");
                    out.add(new PlaceDTO(null,
                            n.path("name").asText(display.isEmpty() ? "" : display.split(",")[0]),
                            display.isEmpty() ? null : display,
                            n.path("lat").asDouble(), n.path("lon").asDouble()));
                }
            }
            return out;
        } catch (Exception e) {
            log.warn("Nominatim search failed: {}", e.getMessage());
            return List.of();
        }
    }

    private PlaceDTO nominatimReverse(double lat, double lon) {
        try {
            JsonNode n = fetch(nominatimBase + "/reverse?lat={lat}&lon={lon}&format=json", lat, lon);
            if (n != null && n.has("display_name")) {
                String display = n.path("display_name").asText("");
                return new PlaceDTO(null, display.split(",")[0], display, lat, lon);
            }
        } catch (Exception e) {
            log.warn("Nominatim reverse failed: {}", e.getMessage());
        }
        return new PlaceDTO(null, "Selected point", null, lat, lon);
    }
}
