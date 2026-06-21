package com.yugo.routing.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

@Data
public class MlEtaResponseDTO {

    @JsonProperty("predicted_seconds")
    private int predictedSeconds;

    @JsonProperty("is_confident")
    private boolean isConfident;

    @JsonProperty("fallback_used")
    private boolean fallbackUsed;
}
