package com.neobank.gateway;

import com.neobank.gateway.config.RateLimiterConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.test.StepVerifier;

import java.net.InetSocketAddress;

@DisplayName("RateLimiterConfig Unit Tests")
class RateLimiterConfigTest {

    private final RateLimiterConfig config = new RateLimiterConfig();

    @Test
    @DisplayName("userKeyResolver: resolves to X-User-Id header value when present")
    void userKeyResolver_resolvesFromHeader() {
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/v1/accounts/my")
                .header("X-User-Id", "user-uuid-123")
                .build();
        ServerWebExchange exchange = MockServerWebExchange.from(request);

        KeyResolver resolver = config.userKeyResolver();

        StepVerifier.create(resolver.resolve(exchange))
                .expectNext("user-uuid-123")
                .verifyComplete();
    }

    @Test
    @DisplayName("userKeyResolver: falls back to remote IP when X-User-Id header is absent")
    void userKeyResolver_fallsBackToIp() {
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/v1/accounts/my")
                .remoteAddress(new InetSocketAddress("127.0.0.1", 8080))
                .build();
        ServerWebExchange exchange = MockServerWebExchange.from(request);

        KeyResolver resolver = config.userKeyResolver();

        StepVerifier.create(resolver.resolve(exchange))
                .expectNext("127.0.0.1")
                .verifyComplete();
    }

    @Test
    @DisplayName("ipKeyResolver: resolves to remote IP address")
    void ipKeyResolver_resolvesFromRemoteAddress() {
        MockServerHttpRequest request = MockServerHttpRequest.post("/api/v1/auth/login")
                .remoteAddress(new InetSocketAddress("192.168.1.50", 8080))
                .build();
        ServerWebExchange exchange = MockServerWebExchange.from(request);

        KeyResolver resolver = config.ipKeyResolver();

        StepVerifier.create(resolver.resolve(exchange))
                .expectNext("192.168.1.50")
                .verifyComplete();
    }
}
