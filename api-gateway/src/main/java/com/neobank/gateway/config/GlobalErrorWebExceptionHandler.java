package com.neobank.gateway.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.web.reactive.error.ErrorWebExceptionHandler;
import org.springframework.cloud.gateway.support.NotFoundException;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeoutException;

/**
 * Catches errors that occur OUTSIDE the JwtAuthenticationFilter's try/catch —
 * e.g. a downstream service being completely down (connection refused),
 * request timeouts, or routes that don't match any predicate (404).
 * Ensures the client NEVER sees a raw stack trace or Spring's default
 * Whitelabel error page, only the consistent ApiResponse-shaped JSON.
 *
 * NOT annotated with @Component — it is registered manually as a @Bean in
 * GatewayBeansConfig with @Order(-2), which is REQUIRED for a WebFlux
 * ErrorWebExceptionHandler to take priority over Spring Boot's built-in
 * DefaultErrorWebExceptionHandler (registered at order -1).
 */
@Slf4j
public class GlobalErrorWebExceptionHandler implements ErrorWebExceptionHandler {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
        ServerHttpResponse response = exchange.getResponse();

        if (response.isCommitted()) {
            return Mono.error(ex);
        }

        HttpStatus status;
        String errorCode;
        String message;

        if (ex instanceof NotFoundException) {
            status = HttpStatus.NOT_FOUND;
            errorCode = "ROUTE_NOT_FOUND";
            message = "No matching route found for this request";
        } else if (ex instanceof TimeoutException) {
            status = HttpStatus.GATEWAY_TIMEOUT;
            errorCode = "UPSTREAM_TIMEOUT";
            message = "The downstream service took too long to respond";
        } else if (ex.getMessage() != null && ex.getMessage().toLowerCase().contains("connection refused")) {
            status = HttpStatus.SERVICE_UNAVAILABLE;
            errorCode = "SERVICE_UNAVAILABLE";
            message = "The requested service is currently unavailable";
        } else {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
            errorCode = "GATEWAY_ERROR";
            message = "An unexpected gateway error occurred";
        }

        log.error("Gateway error [{}]: {}", errorCode, ex.getMessage());

        response.setStatusCode(status);
        response.getHeaders().add("Content-Type", MediaType.APPLICATION_JSON_VALUE);

        Map<String, Object> body = new HashMap<>();
        body.put("success", false);
        body.put("message", message);
        body.put("errorCode", errorCode);
        body.put("timestamp", LocalDateTime.now().toString());

        try {
            byte[] bytes = objectMapper.writeValueAsBytes(body);
            DataBuffer buffer = response.bufferFactory().wrap(bytes);
            return response.writeWith(Mono.just(buffer));
        } catch (Exception e) {
            return response.setComplete();
        }
    }
}
