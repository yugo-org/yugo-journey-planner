package com.yugo.routing.dto.response;

import com.yugo.routing.model.enums.RankPreference;
import com.yugo.routing.model.journey.Journey;
import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class JourneyResponseDTO {
    private List<Journey> journeys;
    private String error;
    private RankPreference appliedPreference;

    public static JourneyResponseDTO of(List<Journey> journeys, RankPreference preference) {
        return JourneyResponseDTO.builder()
                .journeys(journeys)
                .appliedPreference(preference)
                .build();
    }

    public static JourneyResponseDTO error(String message) {
        return JourneyResponseDTO.builder().error(message).build();
    }
}
