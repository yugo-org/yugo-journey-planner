package com.yugo.routing.dto.request;

import lombok.Data;
import org.antlr.v4.runtime.misc.NotNull;

import java.time.LocalDateTime;
import java.util.UUID;

@Data
public class JourneyRequestDTO {

    @NotNull
    private UUID originStopId;

    @NotNull
    private UUID destinationStopId;

    @NotNull
    private LocalDateTime departureTime;

    @NotNull
    private String userRole;  // REGULAR, STUDENT, ELDERLY — used for fare discount

    private int maxTransfers = 2;
}