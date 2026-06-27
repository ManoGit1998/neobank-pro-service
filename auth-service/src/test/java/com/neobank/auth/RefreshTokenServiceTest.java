package com.neobank.auth;

import com.neobank.auth.entity.RefreshToken;
import com.neobank.auth.entity.Role;
import com.neobank.auth.entity.User;
import com.neobank.auth.exception.InvalidTokenException;
import com.neobank.auth.exception.TokenExpiredException;
import com.neobank.auth.repository.RefreshTokenRepository;
import com.neobank.auth.service.RefreshTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("RefreshTokenService Unit Tests")
class RefreshTokenServiceTest {

    @Mock private RefreshTokenRepository refreshTokenRepository;

    private RefreshTokenService refreshTokenService;
    private User mockUser;

    @BeforeEach
    void setUp() {
        refreshTokenService = new RefreshTokenService(refreshTokenRepository);
        ReflectionTestUtils.setField(refreshTokenService, "refreshTokenExpiryDays", 7);

        mockUser = User.builder()
                .id(1L)
                .uuid("test-uuid-123")
                .email("test@neobank.com")
                .role(Role.CUSTOMER)
                .build();
    }

    // ── Create ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("createRefreshToken: revokes old tokens and saves a new one with correct expiry")
    void createRefreshToken_revokesOldAndSavesNew() {
        when(refreshTokenRepository.save(any(RefreshToken.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        RefreshToken result = refreshTokenService.createRefreshToken(mockUser);

        verify(refreshTokenRepository).revokeAllUserTokens(mockUser);

        ArgumentCaptor<RefreshToken> captor = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(captor.capture());

        RefreshToken saved = captor.getValue();
        assertThat(saved.getUser()).isEqualTo(mockUser);
        assertThat(saved.getIsRevoked()).isFalse();
        assertThat(saved.getToken()).isNotBlank();
        assertThat(saved.getExpiresAt()).isAfter(LocalDateTime.now().plusDays(6));
        assertThat(result).isEqualTo(saved);
    }

    // ── Verify and Rotate ────────────────────────────────────────────────────

    @Test
    @DisplayName("verifyAndRotate: valid token gets revoked and a new token is issued")
    void verifyAndRotate_validToken_rotatesSuccessfully() {
        RefreshToken existingToken = RefreshToken.builder()
                .id(1L)
                .token("old-token")
                .user(mockUser)
                .expiresAt(LocalDateTime.now().plusDays(5))
                .isRevoked(false)
                .build();

        when(refreshTokenRepository.findByToken("old-token")).thenReturn(Optional.of(existingToken));
        when(refreshTokenRepository.save(any(RefreshToken.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        RefreshToken newToken = refreshTokenService.verifyAndRotate("old-token");

        assertThat(existingToken.getIsRevoked()).isTrue();   // old token marked revoked
        assertThat(newToken).isNotNull();
        assertThat(newToken.getToken()).isNotEqualTo("old-token");
        verify(refreshTokenRepository, times(2)).save(any(RefreshToken.class)); // revoke old + save new
    }

    @Test
    @DisplayName("verifyAndRotate: token not found throws InvalidTokenException")
    void verifyAndRotate_tokenNotFound_throwsException() {
        when(refreshTokenRepository.findByToken("missing-token")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> refreshTokenService.verifyAndRotate("missing-token"))
                .isInstanceOf(InvalidTokenException.class);
    }

    @Test
    @DisplayName("verifyAndRotate: already-revoked token triggers full user token revocation (reuse attack)")
    void verifyAndRotate_revokedToken_revokesAllAndThrows() {
        RefreshToken revokedToken = RefreshToken.builder()
                .id(1L)
                .token("stolen-token")
                .user(mockUser)
                .expiresAt(LocalDateTime.now().plusDays(5))
                .isRevoked(true)
                .build();

        when(refreshTokenRepository.findByToken("stolen-token")).thenReturn(Optional.of(revokedToken));

        assertThatThrownBy(() -> refreshTokenService.verifyAndRotate("stolen-token"))
                .isInstanceOf(InvalidTokenException.class)
                .hasMessageContaining("revoked");

        verify(refreshTokenRepository).revokeAllUserTokens(mockUser);
    }

    @Test
    @DisplayName("verifyAndRotate: expired token marks itself revoked and throws TokenExpiredException")
    void verifyAndRotate_expiredToken_throwsException() {
        RefreshToken expiredToken = RefreshToken.builder()
                .id(1L)
                .token("expired-token")
                .user(mockUser)
                .expiresAt(LocalDateTime.now().minusDays(1))
                .isRevoked(false)
                .build();

        when(refreshTokenRepository.findByToken("expired-token")).thenReturn(Optional.of(expiredToken));
        when(refreshTokenRepository.save(any(RefreshToken.class))).thenReturn(expiredToken);

        assertThatThrownBy(() -> refreshTokenService.verifyAndRotate("expired-token"))
                .isInstanceOf(TokenExpiredException.class);

        assertThat(expiredToken.getIsRevoked()).isTrue();
    }

    // ── Revoke All ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("revokeAllTokensForUser: delegates to repository")
    void revokeAllTokensForUser_callsRepository() {
        refreshTokenService.revokeAllTokensForUser(mockUser);
        verify(refreshTokenRepository).revokeAllUserTokens(mockUser);
    }

    // ── Scheduled Cleanup ────────────────────────────────────────────────────

    @Test
    @DisplayName("cleanupExpiredTokens: delegates deletion to repository")
    void cleanupExpiredTokens_callsRepository() {
        refreshTokenService.cleanupExpiredTokens();
        verify(refreshTokenRepository).deleteExpiredAndRevokedTokens();
    }
}
