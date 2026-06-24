package com.yugo.routing.model.enums;

public enum RankPreference {
    /** Minimise total travel time (default) */
    FASTEST,
    /** Minimise fare */
    CHEAPEST,
    /** Minimise number of bus changes */
    FEWEST_TRANSFERS,
    /** Balanced: normalised composite of time + fare + transfers */
    BALANCED
}
