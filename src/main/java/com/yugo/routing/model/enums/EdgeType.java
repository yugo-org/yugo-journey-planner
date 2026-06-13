package com.yugo.routing.model.enums;

public enum EdgeType {
    RIDE,      // On a bus between consecutive stops on same route
    TRANSFER,  // Changing routes at the same physical stop (wait penalty)
    WALK       // Walking between two nearby stops (<300m)
}
