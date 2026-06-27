package com.neobank.auth.service;

import com.neobank.auth.entity.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
@Slf4j
public class JwtService {

    @Value("${app.jwt.secret}")
    private String jwtSecret;

    @Value("${app.jwt.access-token-expiry-ms}")
    private long accessTokenExpiryMs;

    private final RedisTemplate<String, String> redisTemplate;

    public JwtService(RedisTemplate<String, String> redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    // ── Token Generation ─────────────────────────────────────────────────────

    public String generateAccessToken(User user) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("role", user.getRole().name());
        claims.put("email", user.getEmail());
        claims.put("firstName", user.getFirstName());
        claims.put("userId", user.getUuid());

        String jti = UUID.randomUUID().toString();  // Unique token ID for blacklisting

        return Jwts.builder()
                .claims(claims)
                .subject(user.getUuid())            // sub = user UUID (not DB id)
                .id(jti)                            // jti claim
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + accessTokenExpiryMs))
                .signWith(getSigningKey())
                .compact();
    }

    // ── Claims Extraction ────────────────────────────────────────────────────

    public Claims extractAllClaims(String token) {
        return Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public String extractUserUuid(String token) {
        return extractAllClaims(token).getSubject();
    }

    public String extractRole(String token) {
        return extractAllClaims(token).get("role", String.class);
    }

    public String extractEmail(String token) {
        return extractAllClaims(token).get("email", String.class);
    }

    public String extractJti(String token) {
        return extractAllClaims(token).getId();
    }

    public Date extractExpiration(String token) {
        return extractAllClaims(token).getExpiration();
    }

    // ── Validation ───────────────────────────────────────────────────────────

    public boolean isTokenValid(String token, User user) {
        try {
            final String userUuid = extractUserUuid(token);
            final String jti = extractJti(token);

            // 1. Subject must match
            if (!userUuid.equals(user.getUuid())) return false;

            // 2. Token must not be expired
            if (isTokenExpired(token)) return false;

            // 3. Token must not be blacklisted (logged out)
            if (isTokenBlacklisted(jti)) return false;

            return true;
        } catch (Exception e) {
            log.warn("JWT validation failed: {}", e.getMessage());
            return false;
        }
    }

    public boolean isTokenExpired(String token) {
        try {
            return extractExpiration(token).before(new Date());
        } catch (ExpiredJwtException e) {
            return true;
        }
    }

    // ── Blacklist (Redis) ────────────────────────────────────────────────────
    // On logout: blacklist the access token until it naturally expires.
    // Key: jwt:blacklist:{jti}  Value: "revoked"  TTL: remaining token lifetime

    public void blacklistToken(String token) {
        try {
            String jti = extractJti(token);
            long expiryMs = extractExpiration(token).getTime() - System.currentTimeMillis();
            if (expiryMs > 0) {
                redisTemplate.opsForValue().set(
                    blacklistKey(jti), "revoked", expiryMs, TimeUnit.MILLISECONDS
                );
            }
        } catch (Exception e) {
            log.error("Failed to blacklist token: {}", e.getMessage());
        }
    }

    public boolean isTokenBlacklisted(String jti) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(blacklistKey(jti)));
    }

    // ── Private helpers ──────────────────────────────────────────────────────

    private SecretKey getSigningKey() {
        byte[] keyBytes = jwtSecret.getBytes(StandardCharsets.UTF_8);
        return Keys.hmacShaKeyFor(keyBytes);
    }

    private String blacklistKey(String jti) {
        return "jwt:blacklist:" + jti;
    }

    public long getAccessTokenExpiryMs() {
        return accessTokenExpiryMs;
    }
}
