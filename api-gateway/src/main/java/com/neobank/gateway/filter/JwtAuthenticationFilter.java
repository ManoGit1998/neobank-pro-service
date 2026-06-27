package com.neobank.gateway.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.neobank.gateway.util.JwtUtil;
import com.neobank.gateway.util.RouteValidator;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.factory.AbstractGatewayFilterFactory;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Custom Gateway filter that validates the JWT on every "secured" route
 * (as defined per-route in application.yml) and forwards user identity
 * downstream via headers, so individual services don't need to re-parse the JWT.
 *
 * Registered as a GatewayFilterFactory so it can be referenced by name
 * ("JwtAuthenticationFilter") directly inside route filter chains in YAML.
 */
@Component
@Slf4j
public class JwtAuthenticationFilter extends AbstractGatewayFilterFactory<JwtAuthenticationFilter.Config> {

    private final JwtUtil jwtUtil;
    private final RouteValidator routeValidator;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public JwtAuthenticationFilter(JwtUtil jwtUtil, RouteValidator routeValidator) {
        super(Config.class);
        this.jwtUtil = jwtUtil;
        this.routeValidator = routeValidator;
    }

    public static class Config {
        // No custom args needed for this filter today; placeholder for future config
        // (e.g. allowedRoles per-route) if RBAC needs route-level granularity later.
    }

    @Override
    public GatewayFilter apply(Config config) {
        return (exchange, chain) -> {
            ServerHttpRequest request = exchange.getRequest();

            if (!routeValidator.isSecured.test(request)) {
                // Public endpoint — skip JWT check entirely
                return chain.filter(exchange);
            }

            // ── Extract Authorization header ─────────────────────────────────
            if (!request.getHeaders().containsKey("Authorization")) {
                return onError(exchange, "Missing Authorization header", HttpStatus.UNAUTHORIZED, "AUTH_HEADER_MISSING");
            }

            String authHeader = request.getHeaders().getOrEmpty("Authorization").get(0);
            if (authHeader == null || !authHeader.startsWith("Bearer ")) {
                return onError(exchange, "Authorization header must start with Bearer", HttpStatus.UNAUTHORIZED, "INVALID_AUTH_HEADER");
            }

            String token = authHeader.substring(7);

            try {
                Claims claims = jwtUtil.validateAndExtractClaims(token);

                String userUuid = jwtUtil.extractUserUuid(claims);
                String role = jwtUtil.extractRole(claims);
                String email = jwtUtil.extractEmail(claims);

                // ── Forward identity downstream via headers ────────────────────
                // Downstream services trust these headers BECAUSE they are only
                // reachable through the gateway on the internal network (never
                // exposed directly to the internet in production).
                ServerHttpRequest mutatedRequest = request.mutate()
                        .header("X-User-Id", userUuid)
                        .header("X-User-Role", role)
                        .header("X-User-Email", email)
                        .build();

                return chain.filter(exchange.mutate().request(mutatedRequest).build());

            } catch (ExpiredJwtException e) {
                return onError(exchange, "Access token has expired", HttpStatus.UNAUTHORIZED, "TOKEN_EXPIRED");
            } catch (JwtException | IllegalArgumentException e) {
                log.warn("JWT validation failed at gateway: {}", e.getMessage());
                return onError(exchange, "Invalid or malformed token", HttpStatus.UNAUTHORIZED, "INVALID_TOKEN");
            }
        };
    }

    /**
     * Writes a consistent JSON error body (matching the ApiResponse shape used
     * across all NeoBank services) directly to the reactive response, short-circuiting
     * the filter chain before it ever reaches a downstream service.
     */
    private Mono<Void> onError(ServerWebExchange exchange, String message, HttpStatus status, String errorCode) {
        ServerHttpResponse response = exchange.getResponse();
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
