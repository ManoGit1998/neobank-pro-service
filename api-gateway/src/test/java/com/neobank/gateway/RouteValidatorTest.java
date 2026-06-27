package com.neobank.gateway;

import com.neobank.gateway.util.RouteValidator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("RouteValidator Unit Tests")
class RouteValidatorTest {

    private final RouteValidator routeValidator = new RouteValidator();

    @Test
    @DisplayName("login endpoint is public — isSecured returns false")
    void loginEndpoint_isNotSecured() {
        var request = MockServerHttpRequest.get("/api/v1/auth/login").build();
        assertThat(routeValidator.isSecured.test(request)).isFalse();
    }

    @Test
    @DisplayName("register endpoint is public — isSecured returns false")
    void registerEndpoint_isNotSecured() {
        var request = MockServerHttpRequest.get("/api/v1/auth/register").build();
        assertThat(routeValidator.isSecured.test(request)).isFalse();
    }

    @Test
    @DisplayName("refresh endpoint is public — isSecured returns false")
    void refreshEndpoint_isNotSecured() {
        var request = MockServerHttpRequest.get("/api/v1/auth/refresh").build();
        assertThat(routeValidator.isSecured.test(request)).isFalse();
    }

    @Test
    @DisplayName("logout endpoint is secured — isSecured returns true")
    void logoutEndpoint_isSecured() {
        var request = MockServerHttpRequest.get("/api/v1/auth/logout").build();
        assertThat(routeValidator.isSecured.test(request)).isTrue();
    }

    @Test
    @DisplayName("account endpoints are secured — isSecured returns true")
    void accountEndpoint_isSecured() {
        var request = MockServerHttpRequest.get("/api/v1/accounts/my").build();
        assertThat(routeValidator.isSecured.test(request)).isTrue();
    }

    @Test
    @DisplayName("transaction endpoints are secured — isSecured returns true")
    void transactionEndpoint_isSecured() {
        var request = MockServerHttpRequest.post("/api/v1/transactions/transfer").build();
        assertThat(routeValidator.isSecured.test(request)).isTrue();
    }

    @Test
    @DisplayName("actuator health endpoint is public — isSecured returns false")
    void actuatorHealth_isNotSecured() {
        var request = MockServerHttpRequest.get("/actuator/health").build();
        assertThat(routeValidator.isSecured.test(request)).isFalse();
    }
}
