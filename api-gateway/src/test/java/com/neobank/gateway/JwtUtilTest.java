package com.neobank.gateway;

import com.neobank.gateway.util.JwtUtil;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("JwtUtil Unit Tests (Gateway)")
class JwtUtilTest {

    private static final String TEST_SECRET =
            "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970";

    private JwtUtil jwtUtil;

    @BeforeEach
    void setUp() {
        jwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(jwtUtil, "jwtSecret", TEST_SECRET);
    }

    private SecretKey signingKey() {
        return Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8));
    }

    private String buildToken(long expiryOffsetMs) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("role", "CUSTOMER");
        claims.put("email", "test@neobank.com");

        return Jwts.builder()
                .claims(claims)
                .subject("test-uuid-123")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + expiryOffsetMs))
                .signWith(signingKey())
                .compact();
    }

    @Test
    @DisplayName("validateAndExtractClaims: valid token returns correct claims")
    void validToken_extractsCorrectClaims() {
        String token = buildToken(900000); // 15 min in the future

        Claims claims = jwtUtil.validateAndExtractClaims(token);

        assertThat(jwtUtil.extractUserUuid(claims)).isEqualTo("test-uuid-123");
        assertThat(jwtUtil.extractRole(claims)).isEqualTo("CUSTOMER");
        assertThat(jwtUtil.extractEmail(claims)).isEqualTo("test@neobank.com");
    }

    @Test
    @DisplayName("validateAndExtractClaims: expired token throws ExpiredJwtException")
    void expiredToken_throwsException() {
        String token = buildToken(-1000); // already expired

        assertThatThrownBy(() -> jwtUtil.validateAndExtractClaims(token))
                .isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    @DisplayName("validateAndExtractClaims: token signed with different secret is rejected")
    void wrongSignature_throwsException() {
        SecretKey otherKey = Keys.hmacShaKeyFor(
                "ZZZ635266556A586E3272357538782F413F4428472B4B6250645367566B5970".getBytes(StandardCharsets.UTF_8)
        );

        String tamperedToken = Jwts.builder()
                .subject("test-uuid-123")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 900000))
                .signWith(otherKey)
                .compact();

        assertThatThrownBy(() -> jwtUtil.validateAndExtractClaims(tamperedToken))
                .isInstanceOf(io.jsonwebtoken.security.SignatureException.class);
    }

    @Test
    @DisplayName("malformed token string throws exception")
    void malformedToken_throwsException() {
        assertThatThrownBy(() -> jwtUtil.validateAndExtractClaims("not.a.valid.jwt.token"))
                .isInstanceOf(io.jsonwebtoken.JwtException.class);
    }
}
