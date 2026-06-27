package com.neobank.auth.service.impl;

import com.neobank.auth.dto.request.ChangePasswordRequest;
import com.neobank.auth.dto.request.LoginRequest;
import com.neobank.auth.dto.request.RefreshTokenRequest;
import com.neobank.auth.dto.request.RegisterRequest;
import com.neobank.auth.dto.response.AuthResponse;
import com.neobank.auth.entity.RefreshToken;
import com.neobank.auth.entity.Role;
import com.neobank.auth.entity.User;
import com.neobank.auth.exception.InvalidCredentialsException;
import com.neobank.auth.exception.UserAlreadyExistsException;
import com.neobank.auth.exception.UserNotFoundException;
import com.neobank.auth.repository.UserRepository;
import com.neobank.auth.service.AuthService;
import com.neobank.auth.service.JwtService;
import com.neobank.auth.service.RefreshTokenService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuthServiceImpl implements AuthService {

    private final UserRepository userRepository;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final PasswordEncoder passwordEncoder;

    // ── Register ─────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public AuthResponse register(RegisterRequest request) {
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new UserAlreadyExistsException(request.getEmail());
        }

        User user = User.builder()
                .firstName(request.getFirstName())
                .lastName(request.getLastName())
                .email(request.getEmail().toLowerCase().trim())
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .phoneNumber(request.getPhoneNumber())
                .role(Role.CUSTOMER)           // default role on self-registration
                .isActive(true)
                .build();

        user = userRepository.save(user);
        log.info("New user registered: uuid={}, email={}", user.getUuid(), user.getEmail());

        return buildAuthResponse(user);
    }

    // ── Login ────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public AuthResponse login(LoginRequest request) {
        User user = userRepository.findByEmail(request.getEmail().toLowerCase().trim())
                .orElseThrow(InvalidCredentialsException::new);

        if (!user.getIsActive()) {
            throw new InvalidCredentialsException();    // same message; don't leak account status
        }

        if (!passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            throw new InvalidCredentialsException();
        }

        log.info("User logged in: uuid={}", user.getUuid());
        return buildAuthResponse(user);
    }

    // ── Refresh Token ────────────────────────────────────────────────────────

    @Override
    @Transactional
    public AuthResponse refreshToken(RefreshTokenRequest request) {
        // Verify the old refresh token and rotate it (issues a new one)
        RefreshToken newRefreshToken = refreshTokenService.verifyAndRotate(request.getRefreshToken());
        User user = newRefreshToken.getUser();

        String newAccessToken = jwtService.generateAccessToken(user);
        log.info("Token refreshed for user: uuid={}", user.getUuid());

        return AuthResponse.builder()
                .accessToken(newAccessToken)
                .refreshToken(newRefreshToken.getToken())
                .tokenType("Bearer")
                .accessTokenExpiresIn(jwtService.getAccessTokenExpiryMs())
                .userUuid(user.getUuid())
                .email(user.getEmail())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .role(user.getRole())
                .build();
    }

    // ── Logout ───────────────────────────────────────────────────────────────

    @Override
    @Transactional
    public void logout(String accessToken) {
        // 1. Blacklist the current access token in Redis (until it expires naturally)
        jwtService.blacklistToken(accessToken);

        // 2. Revoke all refresh tokens for this user in DB
        String userUuid = jwtService.extractUserUuid(accessToken);
        User user = userRepository.findByUuid(userUuid)
                .orElseThrow(() -> new UserNotFoundException(userUuid));

        refreshTokenService.revokeAllTokensForUser(user);
        log.info("User logged out: uuid={}", userUuid);
    }

    // ── Change Password ──────────────────────────────────────────────────────

    @Override
    @Transactional
    public void changePassword(String userUuid, ChangePasswordRequest request) {
        User user = userRepository.findByUuid(userUuid)
                .orElseThrow(() -> new UserNotFoundException(userUuid));

        if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPasswordHash())) {
            throw new InvalidCredentialsException();
        }

        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        userRepository.save(user);

        // Invalidate all sessions after password change
        refreshTokenService.revokeAllTokensForUser(user);
        log.info("Password changed for user: uuid={}", userUuid);
    }

    // ── Private helpers ──────────────────────────────────────────────────────

    private AuthResponse buildAuthResponse(User user) {
        String accessToken = jwtService.generateAccessToken(user);
        RefreshToken refreshToken = refreshTokenService.createRefreshToken(user);

        return AuthResponse.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken.getToken())
                .tokenType("Bearer")
                .accessTokenExpiresIn(jwtService.getAccessTokenExpiryMs())
                .userUuid(user.getUuid())
                .email(user.getEmail())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .role(user.getRole())
                .build();
    }
}
