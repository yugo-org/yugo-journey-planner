package com.yugo.routing.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import lombok.Data;

@Data
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public class MlEtaResponseDTO {
    private int predictedSeconds;
    @JsonProperty("is_confident")
    private boolean isConfident;
    private boolean fallbackUsed;
}
