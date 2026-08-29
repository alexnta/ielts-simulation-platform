package com.ielts.admin.infrastructure;

import com.ielts.admin.domain.AdminUser;
import io.jsonwebtoken.Jwts;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Date;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Service;

@Service
public class AdminTokenService {

    public record IssuedToken(String token, OffsetDateTime expiresAtUtc) {
    }

    private final AdminJwtProperties properties;

    public AdminTokenService(AdminJwtProperties properties) {
        this.properties = properties;
    }

    public IssuedToken issueToken(AdminUser user) {
        if (properties.getSecretKey() == null || properties.getSecretKey().length() < 32) {
            throw new IllegalStateException(
                    "ielts.admin.jwt.secret-key must be configured with at least 32 characters.");
        }

        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plusSeconds(60L * Math.max(1, properties.getLifetimeMinutes()));

        String token = Jwts.builder()
                .issuer(properties.getIssuer())
                .audience().add(properties.getAudience()).and()
                .subject(user.getId().toString())
                .claim("email", user.getEmail())
                .claim("role", user.getRole().displayName())
                .claim("tokenVersion", user.getTokenVersion())
                .issuedAt(Date.from(issuedAt))
                .notBefore(Date.from(issuedAt))
                .expiration(Date.from(expiresAt))
                .signWith(signingKey())
                .compact();

        return new IssuedToken(token, expiresAt.atOffset(ZoneOffset.UTC));
    }

    public SecretKey signingKey() {
        return new SecretKeySpec(properties.getSecretKey().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }
}
