package com.neobank.auth.controller;

import com.neobank.auth.dto.request.ChangePasswordRequest;
import com.neobank.auth.dto.request.LoginRequest;
import com.neobank.auth.dto.request.RefreshTokenRequest;
import com.neobank.auth.dto.request.RegisterRequest;
import com.neobank.auth.dto.response.ApiResponse;
import com.neobank.auth.dto.response.AuthResponse;
import com.neobank.auth.entity.User;
import com.neobank.auth.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "Authentication", description = "JWT Authentication and Authorization APIs")
public class AuthController {

    private final AuthService authService;

    // ── POST /api/v1/auth/register ───────────────────────────────────────────
    @PostMapping("/register")
    @Operation(summary = "Register a new customer account")
    public ResponseEntity<ApiResponse<AuthResponse>> register(
            @Valid @RequestBody RegisterRequest request) {

        AuthResponse authResponse = authService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("User registered successfully", authResponse));
    }

    // ── POST /api/v1/auth/login ──────────────────────────────────────────────
    @PostMapping("/login")
    @Operation(summary = "Login with email and password, returns JWT access + refresh token")
    public ResponseEntity<ApiResponse<AuthResponse>> login(
            @Valid @RequestBody LoginRequest request) {

        AuthResponse authResponse = authService.login(request);
        return ResponseEntity.ok(ApiResponse.success("Login successful", authResponse));
    }

    // ── POST /api/v1/auth/refresh ────────────────────────────────────────────
    @PostMapping("/refresh")
    @Operation(summary = "Rotate refresh token and get a new access token pair")
    public ResponseEntity<ApiResponse<AuthResponse>> refresh(
            @Valid @RequestBody RefreshTokenRequest request) {

        AuthResponse authResponse = authService.refreshToken(request);
        return ResponseEntity.ok(ApiResponse.success("Token refreshed successfully", authResponse));
    }

    // ── POST /api/v1/auth/logout ─────────────────────────────────────────────
    @PostMapping("/logout")
    @Operation(summary = "Logout — blacklists access token and revokes refresh tokens",
               security = @SecurityRequirement(name = "bearerAuth"))
    public ResponseEntity<ApiResponse<Void>> logout(
            @RequestHeader("Authorization") String authorizationHeader) {

        // Extract raw token from "Bearer <token>"
        String accessToken = authorizationHeader.substring(7);
        authService.logout(accessToken);
        return ResponseEntity.ok(ApiResponse.success("Logged out successfully"));
    }

    // ── POST /api/v1/auth/change-password ───────────────────────────────────
    @PostMapping("/change-password")
    @Operation(summary = "Change password — invalidates all existing sessions",
               security = @SecurityRequirement(name = "bearerAuth"))
    public ResponseEntity<ApiResponse<Void>> changePassword(
            @AuthenticationPrincipal User currentUser,
            @Valid @RequestBody ChangePasswordRequest request) {

        authService.changePassword(currentUser.getUuid(), request);
        return ResponseEntity.ok(ApiResponse.success("Password changed successfully. Please login again."));
    }
}
