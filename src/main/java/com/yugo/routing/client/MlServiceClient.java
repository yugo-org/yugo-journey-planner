package com.yugo.routing.client;

import com.yugo.routing.dto.request.MlEtaRequestDTO;
import com.yugo.routing.dto.response.MlEtaResponseDTO;
import com.yugo.routing.dto.response.MlRankResponseDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Map;

// yugo-ml is Python/FastAPI, not a Spring service — does NOT register with Eureka.
// Must use explicit URL from config.
@FeignClient(name = "yugo-ml", url = "${yugo.ml.url:http://yugo-ml:8088}")
public interface MlServiceClient {

    // Return Map not ResponseEntity<Void> — Feign throws decoding Void when body is non-empty
    @GetMapping("/health")
    Map<String, Object> healthCheck();

    @PostMapping("/predict/eta")
    MlEtaResponseDTO predictEta(@RequestBody MlEtaRequestDTO request);

    // Returns MlRankResponse not List<Double> — must match yugo-ml's actual response shape
    @PostMapping("/predict/rank")
    MlRankResponseDTO rankJourneys(@RequestBody Map<String, Object> request);
}