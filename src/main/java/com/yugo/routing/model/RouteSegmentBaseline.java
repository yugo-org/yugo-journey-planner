package com.yugo.routing.model;

import jakarta.persistence.*;
import lombok.Data;

import java.util.UUID;

@Data
@Entity
@Table(name = "route_segment_baselines", schema = "yugo_routing")
public class RouteSegmentBaseline {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "route_id", nullable = false)
    private UUID routeId;

    @Column(name = "from_stop_id", nullable = false)
    private UUID fromStopId;

    @Column(name = "to_stop_id", nullable = false)
    private UUID toStopId;

    @Column(name = "hour_of_day", nullable = false)
    private int hourOfDay;

    @Column(name = "day_of_week", nullable = false)
    private int dayOfWeek;

    @Column(name = "mean_seconds", nullable = false)
    private Double meanSeconds;

    @Column(name = "sample_count", nullable = false)
    private int sampleCount;
}