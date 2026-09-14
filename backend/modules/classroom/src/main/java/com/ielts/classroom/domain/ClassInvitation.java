package com.ielts.classroom.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/** Hashed, single-use invitation into one class role. The bearer token itself is never stored. */
@Entity
@Table(name = "class_invitations", schema = "classroom")
public class ClassInvitation implements Persistable<UUID> {

    @Transient
    private boolean newRecord;

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "class_id", nullable = false)
    private UUID classId;

    @Column(name = "token_hash", nullable = false, length = 64)
    private String tokenHash;

    @Column(name = "role", nullable = false, length = 20)
    private String role;

    @Column(name = "issued_by_kind", nullable = false, length = 20)
    private String issuedByKind;

    @Column(name = "issued_by_id", nullable = false)
    private UUID issuedById;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now(ZoneOffset.UTC);

    @Column(name = "expires_at", nullable = false)
    private OffsetDateTime expiresAt;

    @Column(name = "accepted_at")
    private OffsetDateTime acceptedAt;

    @Column(name = "accepted_by_kind", length = 20)
    private String acceptedByKind;

    @Column(name = "accepted_by_id")
    private UUID acceptedById;

    @Column(name = "revoked_at")
    private OffsetDateTime revokedAt;

    protected ClassInvitation() {
    }

    public ClassInvitation(UUID id, UUID classId, String tokenHash, String role,
            String issuedByKind, UUID issuedById, OffsetDateTime expiresAt) {
        this.id = id;
        this.newRecord = true;
        this.classId = classId;
        this.tokenHash = tokenHash;
        this.role = ClassMember.requireRole(role);
        this.issuedByKind = ClassMember.requireKind(issuedByKind);
        this.issuedById = issuedById;
        this.expiresAt = expiresAt;
    }

    public UUID getClassId() { return classId; }
    public String getTokenHash() { return tokenHash; }
    public String getRole() { return role; }
    public String getIssuedByKind() { return issuedByKind; }
    public UUID getIssuedById() { return issuedById; }
    public OffsetDateTime getExpiresAt() { return expiresAt; }
    public OffsetDateTime getAcceptedAt() { return acceptedAt; }
    public String getAcceptedByKind() { return acceptedByKind; }
    public UUID getAcceptedById() { return acceptedById; }
    public OffsetDateTime getRevokedAt() { return revokedAt; }

    public boolean isOpenAt(OffsetDateTime now) {
        return revokedAt == null && acceptedAt == null && !expiresAt.isBefore(now);
    }

    public boolean wasAcceptedBy(String actorKind, UUID actorId) {
        return acceptedAt != null && actorKind.equals(acceptedByKind) && actorId.equals(acceptedById);
    }

    public void accept(String actorKind, UUID actorId, OffsetDateTime now) {
        acceptedAt = now;
        acceptedByKind = ClassMember.requireKind(actorKind);
        acceptedById = actorId;
    }

    public void revoke(OffsetDateTime now) {
        revokedAt = now;
    }

    @Override
    public UUID getId() { return id; }

    @Override
    public boolean isNew() { return newRecord; }

    @PostPersist
    @PostLoad
    void markNotNew() { this.newRecord = false; }
}
