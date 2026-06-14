package com.yugo.routing.model;

import jakarta.persistence.*;
import lombok.Data;

import java.util.UUID;

@Data
@Entity
@Table(name = "stop_walk_transfers", schema = "yugo_routing")
public class StopWalkTransfer {

    @Id
    @GeneratedValue
    private UUID id;

    @Column(name = "from_stop_id", nullable = false)
    private UUID fromStopId;

    @Column(name = "to_stop_id", nullable = false)
    private UUID toStopId;

    @Column(name = "walk_time_sec", nullable = false)
    private int walkTimeSec;

    @Column(name = "walk_distance_m", nullable = false)
    private double walkDistanceM;
}
