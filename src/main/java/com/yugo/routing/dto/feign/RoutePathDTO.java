package com.yugo.routing.dto.feign;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

/** Just the route's geometry (GeoJSON LineString string) from yugo-route. */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class RoutePathDTO {
    private String path;
}
