package com.yugo.routing.dto.request;

import com.yugo.routing.model.enums.RankPreference;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.UUID;

@Data
@Schema(name = "JourneyRequest", description = "Parameters for planning a bus journey")
public class JourneyRequestDTO {

    @NotNull
    @Schema(description = "Stop UUID where the journey starts", example = "6963da92-6697-4b60-879b-f2dd365df10e")
    private UUID originStopId;

    @NotNull
    @Schema(description = "Stop UUID where the journey ends", example = "721b5016-fa36-4841-8c84-54cc4398d247")
    private UUID destinationStopId;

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
