package com.ielts.candidate.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/**
 * Someone who sits the tests. Deliberately a separate table from the staff
 * accounts: they are different populations with different powers, and sharing
 * one table would make any mistake in role handling a way into the console.
 */
@Entity
@Table(name = "candidates", schema = "candidate")
public class Candidate implements Persistable<UUID> {

    @Transient
    private boolean newRecord;

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    /** The matching key: upper-cased, uniquely indexed, never shown to anyone. */
    @Column(name = "email", nullable = false, length = 256)
    private String email;

    /** The same address as the candidate typed it. This is the one humans read. */
    @Column(name = "display_email", nullable = false, length = 256)
    private String displayEmail;

    @Column(name = "display_name", nullable = false, length = 200)
    private String displayName;

    /** Null for an account that only ever signs in through Google. */
    @Column(name = "password_hash", length = 512)
    private String passwordHash;

    /** Google's stable subject claim, set once the account is linked. */
    @Column(name = "google_subject", length = 64)
    private String googleSubject;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "token_version", nullable = false)
    private int tokenVersion;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now(ZoneOffset.UTC);

    @Column(name = "last_login_at")
    private OffsetDateTime lastLoginAt;

    protected Candidate() {
    }

    public Candidate(UUID id, String email, String displayName, String passwordHash) {
        this.id = id;
        this.newRecord = true;
        this.email = normalizeEmail(email);
        this.displayEmail = email.trim();
        this.displayName = displayName.trim();
        this.passwordHash = passwordHash;
    }

    /** The one place email normalisation lives: trim, then upper-case. */
    public static String normalizeEmail(String email) {
        return email.trim().toUpperCase(Locale.ROOT);
    }

    public void recordLogin(OffsetDateTime loggedInAt) {
        this.lastLoginAt = loggedInAt;
    }

    /**
     * Replaces the password and bumps the token version, so anything already
     * signed in with the old password is signed out rather than left running
     * until the token expires.
     */
    /**
     * Links this account to a Google identity. The subject is only ever set, not
     * changed: re-pointing an existing account at a different Google account
     * would be an account takeover with extra steps.
     */
    public void linkGoogle(String googleSubject) {
        if (this.googleSubject == null) {
            this.googleSubject = googleSubject;
        }
    }

    public String getGoogleSubject() {
        return googleSubject;
    }

    /**
     * Replaces the stored hash with an equivalent one at the current cost, after
     * the password itself has been verified unchanged. The token version is
     * deliberately left alone: nothing about the credential changed, so signing
     * every device out would be punishing the account for the platform's own
     * upgrade.
     */
    public void upgradePasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public void changePassword(String passwordHash) {
        this.passwordHash = passwordHash;
        this.tokenVersion++;
    }

    public void rename(String displayName) {
        this.displayName = displayName.trim();
    }

    @Override
    public UUID getId() {
        return id;
    }

    /**
     * The address as it was typed, for display and for addressing mail to. Use
     * {@link #normalizeEmail(String)} and {@link #getNormalizedEmail()} for
     * anything that has to match one account against another.
     */
    public String getEmail() {
        return displayEmail;
    }

    /** The upper-cased form the unique index and every lookup are built on. */
    public String getNormalizedEmail() {
        return email;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public boolean isActive() {
        return active;
    }

    public int getTokenVersion() {
        return tokenVersion;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getLastLoginAt() {
        return lastLoginAt;
    }

    @Override
    public boolean isNew() {
        return newRecord;
    }

    @PostPersist
    @PostLoad
    void markNotNew() {
        this.newRecord = false;
    }
}
