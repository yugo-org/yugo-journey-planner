CREATE TABLE IF NOT EXISTS yugo_routing.route_segment_baselines (
                                                                    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    route_id        UUID NOT NULL,
    from_stop_id    UUID NOT NULL,
    to_stop_id      UUID NOT NULL,
    hour_of_day     INT NOT NULL CHECK (hour_of_day BETWEEN 0 AND 23),
    day_of_week     INT NOT NULL CHECK (day_of_week BETWEEN 1 AND 7),
    mean_seconds    DOUBLE PRECISION NOT NULL,
    sample_count    INT NOT NULL DEFAULT 0,
    updated_at      TIMESTAMP DEFAULT now(),
    UNIQUE (route_id, from_stop_id, to_stop_id, hour_of_day, day_of_week)
    );

CREATE TABLE IF NOT EXISTS yugo_routing.stop_walk_transfers (
                                                                id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    from_stop_id     UUID NOT NULL,
    to_stop_id       UUID NOT NULL,
    walk_time_sec    INT NOT NULL,
    walk_distance_m  DOUBLE PRECISION NOT NULL,
    UNIQUE (from_stop_id, to_stop_id)
    );

CREATE INDEX IF NOT EXISTS idx_baselines_segment
    ON yugo_routing.route_segment_baselines (route_id, from_stop_id, to_stop_id);

CREATE INDEX IF NOT EXISTS idx_baselines_hour_day
    ON yugo_routing.route_segment_baselines (hour_of_day, day_of_week);