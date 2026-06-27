package com.neobank.auth;

import com.neobank.auth.entity.Role;
import com.neobank.auth.entity.User;
import com.neobank.auth.service.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("JwtService Unit Tests")
class JwtServiceTest {

    @Mock private RedisTemplate<String, String> redisTemplate;
    @Mock private ValueOperations<String, String> valueOperations;

    private JwtService jwtService;
    private User mockUser;

    private static final String TEST_SECRET =
            "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";
    private static final long TEST_EXPIRY_MS = 900000L; // 15 minutes

    @BeforeEach
    void setUp() {
        jwtService = new JwtService(redisTemplate);
        ReflectionTestUtils.setField(jwtService, "jwtSecret", TEST_SECRET);
        ReflectionTestUtils.setField(jwtService, "accessTokenExpiryMs", TEST_EXPIRY_MS);

        mockUser = User.builder()
                .id(1L)
                .uuid("test-uuid-123")
                .email("test@neobank.com")
                .firstName("John")
                .lastName("Doe")
                .role(Role.CUSTOMER)
                .isActive(true)
                .build();
    }

    @Test
    @DisplayName("Generated token should contain correct subject and claims")
    void generateAccessToken_containsCorrectClaims() {
        String token = jwtService.generateAccessToken(mockUser);

        assertThat(token).isNotBlank();
        assertThat(jwtService.extractUserUuid(token)).isEqualTo("test-uuid-123");
        assertThat(jwtService.extractRole(token)).isEqualTo("CUSTOMER");
        assertThat(jwtService.extractEmail(token)).isEqualTo("test@neobank.com");
    }

    @Test
    @DisplayName("Freshly generated token should not be expired")
    void generateAccessToken_notExpiredImmediately() {
        String token = jwtService.generateAccessToken(mockUser);
        assertThat(jwtService.isTokenExpired(token)).isFalse();
    }

    @Test
    @DisplayName("isTokenValid: returns true for valid, non-blacklisted token matching the user")
    void isTokenValid_validToken_returnsTrue() {
        String token = jwtService.generateAccessToken(mockUser);

        when(redisTemplate.hasKey(anyString())).thenReturn(false);

        assertThat(jwtService.isTokenValid(token, mockUser)).isTrue();
    }

    @Test
    @DisplayName("isTokenValid: returns false when subject UUID does not match")
    void isTokenValid_mismatchedUser_returnsFalse() {
        String token = jwtService.generateAccessToken(mockUser);

        User differentUser = User.builder()
                .uuid("different-uuid-456")
                .role(Role.CUSTOMER)
                .build();

        assertThat(jwtService.isTokenValid(token, differentUser)).isFalse();
    }

    @Test
    @DisplayName("isTokenValid: returns false when token is blacklisted")
    void isTokenValid_blacklistedToken_returnsFalse() {
        String token = jwtService.generateAccessToken(mockUser);

        when(redisTemplate.hasKey(anyString())).thenReturn(true);

        assertThat(jwtService.isTokenValid(token, mockUser)).isFalse();
    }

    @Test
    @DisplayName("blacklistToken: stores jti in Redis with TTL matching remaining token life")
    void blacklistToken_storesInRedisWithTtl() {
        String token = jwtService.generateAccessToken(mockUser);
        String jti = jwtService.extractJti(token);

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        jwtService.blacklistToken(token);

        verify(valueOperations).set(
                eq("jwt:blacklist:" + jti),
                eq("revoked"),
                anyLong(),
                any()
        );
    }

    @Test
    @DisplayName("isTokenBlacklisted: returns true when key exists in Redis")
    void isTokenBlacklisted_keyExists_returnsTrue() {
        when(redisTemplate.hasKey("jwt:blacklist:some-jti")).thenReturn(true);
        assertThat(jwtService.isTokenBlacklisted("some-jti")).isTrue();
    }

    @Test
    @DisplayName("isTokenBlacklisted: returns false when key does not exist in Redis")
    void isTokenBlacklisted_keyMissing_returnsFalse() {
        when(redisTemplate.hasKey("jwt:blacklist:some-jti")).thenReturn(false);
        assertThat(jwtService.isTokenBlacklisted("some-jti")).isFalse();
    }

    @Test
    @DisplayName("Each generated token should have a unique jti")
    void generateAccessToken_uniqueJtiPerToken() {
        String token1 = jwtService.generateAccessToken(mockUser);
        String token2 = jwtService.generateAccessToken(mockUser);

        assertThat(jwtService.extractJti(token1)).isNotEqualTo(jwtService.extractJti(token2));
    }
}
