package com.yugo.routing.dto.request;

import com.yugo.routing.model.enums.RankPreference;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.UUID;

@Data
@Schema(name = "JourneyRequest", description = "Parameters for planning a bus journey. "
        + "Give either a stop UUID or a lat/lon per end. Origin snaps to its nearest stop "
        + "(board there, no access walk); destination snaps to nearby stops and the last leg "
        + "is a walk from the alighting stop to the destination point.")
public class JourneyRequestDTO {

    @Schema(description = "Stop UUID where the journey starts (or give originLat/originLon)")
    private UUID originStopId;

    @Schema(description = "Stop UUID where the journey ends (or give destLat/destLon)")
    private UUID destinationStopId;

    @Schema(description = "Origin latitude — snapped to the nearest boarding stop")
    private Double originLat;
    @Schema(description = "Origin longitude")
    private Double originLon;

    @Schema(description = "Destination latitude — a walk leg bridges the nearest stop to here")
    private Double destLat;
    @Schema(description = "Destination longitude")
    private Double destLon;

    @Schema(description = "Maximum number of bus changes allowed", defaultValue = "2", minimum = "0", maximum = "5")
    private int maxTransfers = 2;

    @Schema(description = """
            How to rank and sort the returned journey options:
            - FASTEST — minimise total travel time (default)
            - CHEAPEST — minimise total fare
            - FEWEST_TRANSFERS — minimise number of bus changes
            - BALANCED — normalised composite of time + fare + transfers
            """,
            defaultValue = "FASTEST")
    private RankPreference preference = RankPreference.FASTEST;
}
