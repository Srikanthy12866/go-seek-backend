package com.example.taskmanager.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {
    private final SecretKey key;
    private final long expirationMinutes;
    private final String issuer;
    private final String audience;

    public JwtService(
            @Value("${app.jwt.secret}") String base64Secret,
            @Value("${app.jwt.expiration-minutes:60}") long expirationMinutes,
            @Value("${app.jwt.issuer:go-seek-auth}") String issuer,
            @Value("${app.jwt.audience:go-seek-ecosystem}") String audience) {
        this.key = deriveKey(base64Secret);
        this.expirationMinutes = expirationMinutes;
        this.issuer = issuer;
        this.audience = audience;
    }

    static SecretKey deriveKey(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalArgumentException("JWT secret must not be blank");
        }
        String trimmed = secret.trim();
        byte[] keyBytes;
        try {
            byte[] decoded = Decoders.BASE64.decode(trimmed);
            keyBytes = decoded.length >= 32 ? decoded : sha256(trimmed);
        } catch (Exception e) {
            keyBytes = sha256(trimmed);
        }
        return Keys.hmacShaKeyFor(keyBytes);
    }

    private static byte[] sha256(String input) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    public String generateToken(String subject) {
        return generateToken(subject, "USER", null);
    }

    public String generateToken(String subject, String role, String name) {
        return generateToken(subject, role, name, null, null);
    }

    public String generateToken(String subject, String role, String name, Long userId, Instant createdAt) {
        return generateToken(subject, role, name, userId, createdAt, null, null);
    }

    public String generateToken(
            String subject,
            String role,
            String name,
            Long userId,
            Instant createdAt,
            java.util.List<String> roles,
            java.util.List<String> assetAccess) {
        Instant now = Instant.now();
        Instant expiry = now.plusSeconds(expirationMinutes * 60);
        String normalizedRole = (role == null || role.isBlank()) ? "USER" : role.trim().toUpperCase();
        var builder = Jwts.builder()
                .id(UUID.randomUUID().toString())
                .issuer(issuer)
                .audience().add(audience).and()
                .subject(subject)
                .claim("role", normalizedRole)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry));
        if (name != null && !name.isBlank()) {
            builder.claim("name", name);
        }
        if (userId != null) {
            builder.claim("userId", userId);
        }
        if (createdAt != null) {
            builder.claim("createdAt", createdAt.toString());
        }
        if (roles != null && !roles.isEmpty()) {
            builder.claim("roles", roles);
        }
        if (assetAccess != null) {
            builder.claim("assetAccess", assetAccess);
        }
        return builder.signWith(key).compact();
    }

    public Claims validateAndExtractClaims(String token) {
        return Jwts.parser()
                .verifyWith(key)
                .requireIssuer(issuer)
                .requireAudience(audience)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public String extractSubject(String token) {
        return validateAndExtractClaims(token).getSubject();
    }

    public String extractRole(Claims claims) {
        Object role = claims.get("role");
        return role != null && !role.toString().isBlank() ? role.toString().trim().toUpperCase() : "USER";
    }

    public String extractName(Claims claims) {
        Object name = claims.get("name");
        return name != null && !name.toString().isBlank() ? name.toString().trim() : null;
    }

    public Long extractUserId(Claims claims) {
        Object raw = claims.get("userId");
        if (raw instanceof Number num) {
            return num.longValue();
        }
        if (raw != null && !raw.toString().isBlank()) {
            try {
                return Long.parseLong(raw.toString().trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    public Instant extractCreatedAt(Claims claims) {
        Object raw = claims.get("createdAt");
        if (raw != null && !raw.toString().isBlank()) {
            try {
                return Instant.parse(raw.toString().trim());
            } catch (Exception ignored) {
                return null;
            }
        }
        return null;
    }

    public java.util.List<String> extractRoles(Claims claims) {
        Object raw = claims.get("roles");
        if (raw instanceof java.util.Collection<?> col) {
            java.util.List<String> out = new java.util.ArrayList<>();
            for (Object item : col) {
                if (item != null && !item.toString().isBlank()) {
                    out.add(item.toString().trim().toUpperCase());
                }
            }
            if (!out.isEmpty()) return java.util.List.copyOf(out);
        }
        return java.util.List.of(extractRole(claims));
    }

    public java.util.List<String> extractAssetAccess(Claims claims) {
        Object raw = claims.get("assetAccess");
        if (raw == null) {
            raw = claims.get("permissions");
        }
        if (raw instanceof java.util.Collection<?> col) {
            java.util.List<String> out = new java.util.ArrayList<>();
            for (Object item : col) {
                if (item != null && !item.toString().isBlank()) {
                    out.add(item.toString().trim().toLowerCase());
                }
            }
            return java.util.List.copyOf(out);
        }
        return null;
    }
}
