package com.yugo.routing.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Value("${api.gateway-url:https://api.yugoo.online}")
    private String gatewayUrl;

    @Bean
    public OpenAPI yugoOpenAPI() {
        return new OpenAPI()
                .info(new Info().title("Yugo Routing Service").version("1.0")
                        .description("Journey planning and route finding"))
                .addServersItem(new Server().url(gatewayUrl).description("Gateway"))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"))
                .components(new Components().addSecuritySchemes("bearerAuth",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP)
                                .scheme("bearer").bearerFormat("JWT")));
    }
}
