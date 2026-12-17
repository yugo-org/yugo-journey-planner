package com.yugo.routing.client;

import feign.RequestInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;

/** Not a @Configuration on purpose: applies only to the client that names it. */
public class InternalAuthFeignConfig {

    @Bean
    RequestInterceptor internalSecretInterceptor(@Value("${internal.api.secret}") String secret) {
        return template -> template.header("X-Internal-Secret", secret);
    }
}
