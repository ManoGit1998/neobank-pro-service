package com.neobank.auth.service;

import com.neobank.auth.entity.RefreshToken;
import com.neobank.auth.entity.User;
import com.neobank.auth.exception.InvalidTokenException;
import com.neobank.auth.exception.TokenExpiredException;
import com.neobank.auth.repository.RefreshTokenRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class RefreshTokenService {

    private final RefreshTokenRepository refreshTokenRepository;

    @Value("${app.jwt.refresh-token-expiry-days}")
    private int refreshTokenExpiryDays;

    // ── Create ───────────────────────────────────────────────────────────────

    @Transactional
    public RefreshToken createRefreshToken(User user) {
        // Revoke all previous refresh tokens for this user (single session strategy)
        refreshTokenRepository.revokeAllUserTokens(user);

        RefreshToken token = RefreshToken.builder()
                .token(UUID.randomUUID().toString())   // plain UUID stored (no sensitive data in it)
                .user(user)
                .expiresAt(LocalDateTime.now().plusDays(refreshTokenExpiryDays))
                .isRevoked(false)
                .build();

        return refreshTokenRepository.save(token);
    }

    // ── Verify & Rotate ──────────────────────────────────────────────────────

    @Transactional
    public RefreshToken verifyAndRotate(String rawToken) {
        RefreshToken existing = refreshTokenRepository.findByToken(rawToken)
                .orElseThrow(() -> new InvalidTokenException("Refresh token not found"));

        if (existing.getIsRevoked()) {
            // Possible token reuse attack — revoke ALL tokens for this user
            log.warn("Revoked refresh token reuse detected for user: {}", existing.getUser().getUuid());
            refreshTokenRepository.revokeAllUserTokens(existing.getUser());
            throw new InvalidTokenException("Refresh token has been revoked");
        }

        if (existing.isExpired()) {
            existing.setIsRevoked(true);
            refreshTokenRepository.save(existing);
            throw new TokenExpiredException();
        }

        // Revoke used token (rotation) and issue a new one
        existing.setIsRevoked(true);
        refreshTokenRepository.save(existing);

        return createRefreshToken(existing.getUser());
    }

    // ── Revoke All (Logout) ──────────────────────────────────────────────────

    @Transactional
    public void revokeAllTokensForUser(User user) {
        refreshTokenRepository.revokeAllUserTokens(user);
        log.info("All refresh tokens revoked for user: {}", user.getUuid());
    }

    // ── Scheduled Cleanup ────────────────────────────────────────────────────

    @Scheduled(cron = "0 0 2 * * *")   // 2 AM every day
    @Transactional
    public void cleanupExpiredTokens() {
        log.info("Running scheduled cleanup of expired/revoked refresh tokens");
        refreshTokenRepository.deleteExpiredAndRevokedTokens();
    }
}
