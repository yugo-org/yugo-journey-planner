package com.yugo.routing.dto.request;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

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

    private String userRole = "REGULAR";  // REGULAR, STUDENT, ELDERLY — fare discount

    private int maxTransfers = 2;
}