package com.neobank.gateway.config;

import org.springframework.boot.web.reactive.error.ErrorWebExceptionHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;

@Configuration
public class GatewayBeansConfig {

    /**
     * Spring Boot registers its own DefaultErrorWebExceptionHandler at order -1.
     * Ours must be lower (more negative) to run first and fully take over
     * error formatting for the gateway.
     */
    @Bean
    @Order(-2)
    public ErrorWebExceptionHandler globalErrorWebExceptionHandler() {
        return new GlobalErrorWebExceptionHandler();
    }
}
