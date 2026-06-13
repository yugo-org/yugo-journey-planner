package com.yugo.routing.dto.response;

import lombok.Data;

@Data
public class MlEtaResponseDTO {
    private int predictedSeconds;
    private boolean isConfident;  // false = segment unseen in training, use next tier
    private boolean fallbackUsed;
}
