package com.ielts.admin.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(name = "admin_users", schema = "admin")
public class AdminUser {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    /** The matching key: upper-cased, uniquely indexed, never shown to anyone. */
    @Column(name = "email", nullable = false, length = 256)
    private String email;

    /** The same address as it was typed. This is the one humans read. */
    @Column(name = "display_email", nullable = false, length = 256)
    private String displayEmail;

    @Column(name = "password_hash", nullable = false, length = 512)
    private String passwordHash;

    @Convert(converter = AdminRoleConverter.class)
    @Column(name = "role", nullable = false)
    private AdminRole role = AdminRole.ADMIN;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "token_version", nullable = false)
    private int tokenVersion;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now(ZoneOffset.UTC);

    @Column(name = "last_login_at")
    private OffsetDateTime lastLoginAt;

    protected AdminUser() {
    }

    public AdminUser(UUID id, String email, String passwordHash) {
        this(id, email, passwordHash, AdminRole.ADMIN);
    }

    public AdminUser(UUID id, String email, String passwordHash, AdminRole role) {
        this.id = id;
        this.email = normalizeEmail(email);
        this.displayEmail = email.trim();
        this.passwordHash = passwordHash;
        this.role = role;
    }

    /** The one place email normalisation lives: trim, then upper-case. */
    public static String normalizeEmail(String email) {
        return email.trim().toUpperCase(java.util.Locale.ROOT);
    }

    public UUID getId() {
        return id;
    }

    /**
     * The address as it was typed, for display and for the marker-of-record
     * stamped on a marked essay. Use {@link #normalizeEmail(String)} and
     * {@link #getNormalizedEmail()} for anything that matches one account
     * against another.
     */
    public String getEmail() {
        return displayEmail;
    }

    /** The upper-cased form the unique index and every lookup are built on. */
    public String getNormalizedEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public AdminRole getRole() {
        return role;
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

    public void recordLogin(OffsetDateTime loggedInAt) {
        this.lastLoginAt = loggedInAt;
    }

    /**
     * Replaces the password hash and bumps the token version so previously issued
     * JWTs are rejected immediately instead of waiting for expiry.
     */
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

    public void deactivate() {
        this.active = false;
        this.tokenVersion++;
    }

    public void activate() {
        this.active = true;
        this.tokenVersion++;
    }
}
