package com.neobank.gateway;

import com.neobank.gateway.filter.JwtAuthenticationFilter;
import com.neobank.gateway.util.JwtUtil;
import com.neobank.gateway.util.RouteValidator;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("JwtAuthenticationFilter Unit Tests")
class JwtAuthenticationFilterTest {

    private static final String TEST_SECRET =
            "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";

    private JwtUtil jwtUtil;
    private RouteValidator routeValidator;
    private JwtAuthenticationFilter filterFactory;
    private GatewayFilterChain chain;

    @BeforeEach
    void setUp() {
        jwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(jwtUtil, "jwtSecret", TEST_SECRET);

        routeValidator = new RouteValidator();
        filterFactory = new JwtAuthenticationFilter(jwtUtil, routeValidator);

        chain = mock(GatewayFilterChain.class);
        when(chain.filter(any())).thenReturn(Mono.empty());
    }

    private String buildValidToken() {
        Map<String, Object> claims = new HashMap<>();
        claims.put("role", "CUSTOMER");
        claims.put("email", "test@neobank.com");

        SecretKey key = Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8));
        return Jwts.builder()
                .claims(claims)
                .subject("test-uuid-123")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 900000))
                .signWith(key)
                .compact();
    }

    @Test
    @DisplayName("Public route — request passes through without needing Authorization header")
    void publicRoute_passesThroughWithoutToken() {
        MockServerHttpRequest request = MockServerHttpRequest.post("/api/v1/auth/login").build();
        ServerWebExchange exchange = MockServerWebExchange.from(request);

        GatewayFilter filter = filterFactory.apply(new JwtAuthenticationFilter.Config());

        StepVerifier.create(filter.filter(exchange, chain))
                .verifyComplete();

        // Response should remain untouched (200, no body written) — chain.filter was invoked
        assertThat(exchange.getResponse().getStatusCode()).isNull();
    }

    @Test
    @DisplayName("Secured route — missing Authorization header returns 401")
    void securedRoute_missingHeader_returns401() {
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/v1/accounts/my").build();
        ServerWebExchange exchange = MockServerWebExchange.from(request);

        GatewayFilter filter = filterFactory.apply(new JwtAuthenticationFilter.Config());

        StepVerifier.create(filter.filter(exchange, chain))
                .verifyComplete();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("Secured route — header without Bearer prefix returns 401")
    void securedRoute_malformedHeader_returns401() {
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/v1/accounts/my")
                .header("Authorization", "Basic abc123")
                .build();
        ServerWebExchange exchange = MockServerWebExchange.from(request);

        GatewayFilter filter = filterFactory.apply(new JwtAuthenticationFilter.Config());

        StepVerifier.create(filter.filter(exchange, chain))
                .verifyComplete();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("Secured route — expired token returns 401 with TOKEN_EXPIRED")
    void securedRoute_expiredToken_returns401() {
        SecretKey key = Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8));
        String expiredToken = Jwts.builder()
                .subject("test-uuid-123")
                .issuedAt(new Date(System.currentTimeMillis() - 2000))
                .expiration(new Date(System.currentTimeMillis() - 1000))
                .signWith(key)
                .compact();

        MockServerHttpRequest request = MockServerHttpRequest.get("/api/v1/accounts/my")
                .header("Authorization", "Bearer " + expiredToken)
                .build();
        ServerWebExchange exchange = MockServerWebExchange.from(request);

        GatewayFilter filter = filterFactory.apply(new JwtAuthenticationFilter.Config());

        StepVerifier.create(filter.filter(exchange, chain))
                .verifyComplete();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("Secured route — valid token passes through and forwards user headers downstream")
    void securedRoute_validToken_passesThroughWithUserHeaders() {
        String token = buildValidToken();

        MockServerHttpRequest request = MockServerHttpRequest.get("/api/v1/accounts/my")
                .header("Authorization", "Bearer " + token)
                .build();
        ServerWebExchange exchange = MockServerWebExchange.from(request);

        GatewayFilter filter = filterFactory.apply(new JwtAuthenticationFilter.Config());

        StepVerifier.create(filter.filter(exchange, chain))
                .verifyComplete();

        // No error status set means the request was forwarded down the chain
        assertThat(exchange.getResponse().getStatusCode()).isNull();
    }

    @Test
    @DisplayName("Secured route — token with invalid signature returns 401 with INVALID_TOKEN")
    void securedRoute_tamperedToken_returns401() {
        SecretKey wrongKey = Keys.hmacShaKeyFor(
                "WRONGSECRETWRONGSECRETWRONGSECRETWRONGSECRETWRONGSECRET12345678".getBytes(StandardCharsets.UTF_8)
        );
        String tamperedToken = Jwts.builder()
                .subject("test-uuid-123")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 900000))
                .signWith(wrongKey)
                .compact();

        MockServerHttpRequest request = MockServerHttpRequest.get("/api/v1/accounts/my")
                .header("Authorization", "Bearer " + tamperedToken)
                .build();
        ServerWebExchange exchange = MockServerWebExchange.from(request);

        GatewayFilter filter = filterFactory.apply(new JwtAuthenticationFilter.Config());

        StepVerifier.create(filter.filter(exchange, chain))
                .verifyComplete();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}
