package com.yugo.routing.dto.response;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class StopPoint {
    private UUID id;
    private String name;
    private double lat;
    private double lon;
}
