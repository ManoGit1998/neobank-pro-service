package com.neobank.gateway.config;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import reactor.core.publisher.Mono;

/**
 * Defines the "bucket" each rate limit is tracked against in Redis.
 *
 * - ipKeyResolver: used on PUBLIC routes (login/register/refresh) where there's
 *   no JWT yet to identify the caller — rate limit by client IP to slow down
 *   brute-force / credential-stuffing attempts.
 *
 * - userKeyResolver: used on SECURED routes where JwtAuthenticationFilter has
 *   already run and attached X-User-Id — rate limit per authenticated user
 *   instead of per IP (fairer behind NATs/corporate proxies where many users
 *   share one IP).
 */
@Configuration
public class RateLimiterConfig {

    @Bean
    public KeyResolver ipKeyResolver() {
        return exchange -> {
            String ip = exchange.getRequest().getRemoteAddress() != null
                    ? exchange.getRequest().getRemoteAddress().getAddress().getHostAddress()
                    : "unknown";
            return Mono.just(ip);
        };
    }

    @Bean
    @Primary
    public KeyResolver userKeyResolver() {
        return exchange -> {
            String userId = exchange.getRequest().getHeaders().getFirst("X-User-Id");
            if (userId != null) {
                return Mono.just(userId);
            }
            // Fallback to IP if somehow no user header is present (shouldn't happen
            // since JwtAuthenticationFilter runs before RequestRateLimiter in the chain)
            String ip = exchange.getRequest().getRemoteAddress() != null
                    ? exchange.getRequest().getRemoteAddress().getAddress().getHostAddress()
                    : "unknown";
            return Mono.just(ip);
        };
    }
}
