package com.yugo.routing.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.UUID;

@FeignClient(name = "yugo-auth", configuration = InternalAuthFeignConfig.class)
public interface AuthServiceClient {

    @GetMapping("/internal/users/{userId}/type")
    String getUserType(@PathVariable UUID userId);
}
