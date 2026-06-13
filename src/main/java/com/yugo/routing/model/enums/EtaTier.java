package com.yugo.routing.model.enums;

public enum EtaTier {
    ML,          // Tier 0 — XGBoost prediction from yugo-ml
    LIVE,        // Tier 1 — Real-time GPS speed from yugo-tracking (last 30 min, ≥2 samples)
    HISTORICAL,  // Tier 2 — DB average by hour+day (≥10 samples in route_segment_baselines)
    STATIC,      // Tier 3 — Manually measured field baseline from yugo-route
    DEFAULT      // Tier 4 — distance ÷ 15 km/h, always available
}
