package com.ielts.candidate.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/**
 * One outstanding request to reset a forgotten password.
 *
 * <p>The token is emailed and only its hash is kept, on the same reasoning as a
 * password: this table is a list of ways into accounts, so reading it must not
 * be enough to use it. It is single use and short lived because a reset link
 * sitting in an old inbox is a standing key to the account.
 */
@Entity
@Table(name = "password_resets", schema = "candidate")
public class PasswordReset implements Persistable<UUID> {

    /** Long enough that guessing is hopeless; the token never has to be typed. */
    private static final int TOKEN_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    /** A freshly minted request, and the token to email. Only this returns it. */
    public record Issued(PasswordReset reset, String token) {
    }

    @Transient
    private boolean newRecord;

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "candidate_id", nullable = false)
    private UUID candidateId;

    @Column(name = "token_hash", nullable = false, length = 128)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false)
    private OffsetDateTime expiresAt;

    @Column(name = "used_at")
    private OffsetDateTime usedAt;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    protected PasswordReset() {
    }

    private PasswordReset(UUID id, UUID candidateId, String tokenHash, OffsetDateTime now, int lifetimeMinutes) {
        this.id = id;
        this.newRecord = true;
        this.candidateId = candidateId;
        this.tokenHash = tokenHash;
        this.createdAt = now;
        this.expiresAt = now.plusMinutes(lifetimeMinutes);
    }

    public static Issued issue(UUID candidateId, OffsetDateTime now, int lifetimeMinutes) {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        return new Issued(
                new PasswordReset(UUID.randomUUID(), candidateId, hash(token), now, lifetimeMinutes),
                token);
    }

    /** SHA-256 is right here and not for passwords: the token is already random. */
    public static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required.", exception);
        }
    }

    public boolean isUsable(OffsetDateTime now) {
        return usedAt == null && now.isBefore(expiresAt);
    }

    public void markUsed(OffsetDateTime now) {
        this.usedAt = now;
    }

    @Override
    public UUID getId() {
        return id;
    }

    @Override
    public boolean isNew() {
        return newRecord;
    }

    public UUID getCandidateId() {
        return candidateId;
    }

    public OffsetDateTime getExpiresAt() {
        return expiresAt;
    }
}
