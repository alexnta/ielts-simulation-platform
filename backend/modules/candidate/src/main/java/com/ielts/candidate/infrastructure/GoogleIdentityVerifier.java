package com.ielts.candidate.infrastructure;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Jwk;
import io.jsonwebtoken.security.JwkSet;
import io.jsonwebtoken.security.Jwks;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.Key;
import java.security.PublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Checks a Google id token before it is allowed to mean anything.
 *
 * <p>The token arrives from the browser, so none of it is trusted until the
 * signature is verified against Google's published keys and the audience is
 * confirmed to be this application. Skipping the audience check is the classic
 * hole: a token Google issued for some other site is perfectly valid and would
 * otherwise sign its bearer in here as whoever it names.
 */
@Component
public class GoogleIdentityVerifier {

    /** What the token says about the person, once it is known to be genuine. */
    public record GoogleIdentity(String subject, String email, String displayName) {
    }

    private static final Set<String> ISSUERS = Set.of("accounts.google.com", "https://accounts.google.com");
    private static final Duration FETCH_TIMEOUT = Duration.ofSeconds(5);

    private final CandidateGoogleProperties properties;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(FETCH_TIMEOUT).build();

    private volatile Map<String, PublicKey> keysByKid = Map.of();
    private volatile Instant keysExpireAt = Instant.EPOCH;

    public GoogleIdentityVerifier(CandidateGoogleProperties properties) {
        this.properties = properties;
    }

    /**
     * Empty for anything that is not a currently valid Google id token issued to
     * this application, with a verified email address. The caller is told only
     * that it failed, never which check failed.
     */
    public Optional<GoogleIdentity> verify(String idToken) {
        if (!properties.isEnabled() || idToken == null || idToken.isBlank()) {
            return Optional.empty();
        }

        try {
            Claims claims = Jwts.parser()
                    .keyLocator((io.jsonwebtoken.Header header) -> locate(header.get("kid")))
                    .requireAudience(properties.getClientId())
                    .clockSkewSeconds(30)
                    .build()
                    .parseSignedClaims(idToken)
                    .getPayload();

            if (!ISSUERS.contains(claims.getIssuer())) {
                return Optional.empty();
            }

            // An unverified address would let anyone claim an account by signing
            // up to Google with somebody else's email and never proving it.
            if (!Boolean.TRUE.equals(claims.get("email_verified", Boolean.class))) {
                return Optional.empty();
            }

            String email = claims.get("email", String.class);
            String subject = claims.getSubject();
            if (email == null || email.isBlank() || subject == null || subject.isBlank()) {
                return Optional.empty();
            }

            String name = claims.get("name", String.class);
            return Optional.of(new GoogleIdentity(
                    subject, email, name == null || name.isBlank() ? email : name));
        } catch (Exception exception) {
            // A bad signature, a wrong audience, an expired token and an
            // unreachable key endpoint all end here: none of them signs anyone in.
            return Optional.empty();
        }
    }

    private Key locate(Object kid) {
        if (kid == null) {
            return null;
        }

        Map<String, PublicKey> keys = currentKeys();
        PublicKey key = keys.get(kid.toString());
        if (key != null) {
            return key;
        }

        // Google rotates keys; an unknown kid usually means the cache is stale
        // rather than that the token is forged, so it is worth one refetch.
        return refreshKeys().get(kid.toString());
    }

    private Map<String, PublicKey> currentKeys() {
        return Instant.now().isBefore(keysExpireAt) ? keysByKid : refreshKeys();
    }

    private synchronized Map<String, PublicKey> refreshKeys() {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(properties.getJwksUri()))
                    .timeout(FETCH_TIMEOUT)
                    .GET()
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                return keysByKid;
            }

            JwkSet set = Jwks.setParser().build().parse(response.body());
            Map<String, PublicKey> loaded = new HashMap<>();
            for (Jwk<?> jwk : set.getKeys()) {
                if (jwk.toKey() instanceof PublicKey publicKey && jwk.getId() != null) {
                    loaded.put(jwk.getId(), publicKey);
                }
            }

            if (loaded.isEmpty()) {
                return keysByKid;
            }

            keysByKid = Map.copyOf(loaded);
            keysExpireAt = Instant.now().plus(Duration.ofMinutes(Math.max(1, properties.getJwksCacheMinutes())));
            return keysByKid;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return keysByKid;
        } catch (Exception exception) {
            // Keep whatever was last known good rather than locking everyone out
            // because Google was briefly unreachable.
            return keysByKid;
        }
    }
}
