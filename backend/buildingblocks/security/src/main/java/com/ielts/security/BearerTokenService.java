package com.ielts.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.Optional;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

/**
 * Issues and reads the bearer tokens one module hands out.
 *
 * <p>Every token carries a token version. Bumping the version on the account —
 * a password change, a deactivation — invalidates every token already issued
 * for it, instead of leaving them usable until they expire.
 */
public class BearerTokenService {

    /** A parsed token, with only what a caller needs to decide anything. */
    public record TokenClaims(String subject, String email, String role, int tokenVersion) {
    }

    public record IssuedToken(String token, OffsetDateTime expiresAtUtc) {
    }

    private static final long CLOCK_SKEW_SECONDS = 30;
    private static final int MINIMUM_SECRET_LENGTH = 32;

    private final BearerTokenProperties properties;

    public BearerTokenService(BearerTokenProperties properties) {
        this.properties = properties;
    }

    public IssuedToken issue(String subject, String email, String role, int tokenVersion) {
        requireUsableSecret();

        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plusSeconds(60L * Math.max(1, properties.getLifetimeMinutes()));
        String token = Jwts.builder()
                .issuer(properties.getIssuer())
                .audience().add(properties.getAudience()).and()
                .subject(subject)
                .claim("email", email)
                .claim("role", role)
                .claim("tokenVersion", tokenVersion)
                .issuedAt(Date.from(issuedAt))
                .notBefore(Date.from(issuedAt))
                .expiration(Date.from(expiresAt))
                .signWith(signingKey())
                .compact();

        return new IssuedToken(token, expiresAt.atOffset(ZoneOffset.UTC));
    }

    /**
     * Empty for anything this service should not act on: a bad signature, an
     * expired token, or one addressed to a different audience.
     */
    public Optional<TokenClaims> read(String token) {
        if (properties.getSecretKey() == null || properties.getSecretKey().length() < MINIMUM_SECRET_LENGTH) {
            return Optional.empty();
        }

        Claims claims;
        try {
            claims = Jwts.parser()
                    .verifyWith(signingKey())
                    .clockSkewSeconds(CLOCK_SKEW_SECONDS)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
        } catch (JwtException | IllegalArgumentException ex) {
            return Optional.empty();
        }

        if (!properties.getIssuer().equals(claims.getIssuer())
                || !claims.getAudience().contains(properties.getAudience())) {
            return Optional.empty();
        }

        String subject = claims.getSubject();
        Integer tokenVersion = claims.get("tokenVersion", Integer.class);
        String role = claims.get("role", String.class);
        if (subject == null || tokenVersion == null || role == null) {
            return Optional.empty();
        }

        return Optional.of(new TokenClaims(subject, claims.get("email", String.class), role, tokenVersion));
    }

    private void requireUsableSecret() {
        if (properties.getSecretKey() == null || properties.getSecretKey().length() < MINIMUM_SECRET_LENGTH) {
            throw new IllegalStateException(
                    "A signing secret of at least " + MINIMUM_SECRET_LENGTH + " characters must be configured.");
        }
    }

    private SecretKey signingKey() {
        return new SecretKeySpec(properties.getSecretKey().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }
}
