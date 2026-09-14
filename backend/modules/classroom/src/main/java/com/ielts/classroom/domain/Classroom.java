package com.ielts.classroom.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/**
 * A class: a teacher, the students who joined it, and the papers set for them.
 *
 * <p>It holds a teacher id and no teacher, and its members hold candidate ids
 * and no candidates. Those people belong to the Admin and Candidate modules;
 * this one owns the fact that they are in a room together.
 */
@Entity
@Table(name = "classes", schema = "classroom")
public class Classroom implements Persistable<UUID> {

    /**
     * No I, O, 0 or 1. The code is read aloud or off a board and typed on a
     * phone, and every pair in that set is one somebody gets wrong.
     */
    private static final char[] CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
    private static final int CODE_LENGTH = 6;
    private static final SecureRandom RANDOM = new SecureRandom();

    @Transient
    private boolean newRecord;

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "join_code", nullable = false, length = 16)
    private String joinCode;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "teacher_id")
    private UUID teacherId;

    @Column(name = "is_archived", nullable = false)
    private boolean archived;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now(ZoneOffset.UTC);

    protected Classroom() {
    }

    public Classroom(UUID id, String name, UUID teacherId, String joinCode) {
        this.id = id;
        this.newRecord = true;
        this.name = requireName(name);
        this.teacherId = teacherId;
        this.joinCode = joinCode;
    }

    /**
     * A fresh code. Uniqueness is the database's to enforce — this draws one and
     * the caller retries on the constraint, which is cheaper and more honest
     * than reading the table first and racing anyway.
     */
    public static String newJoinCode() {
        StringBuilder code = new StringBuilder(CODE_LENGTH);
        for (int index = 0; index < CODE_LENGTH; index++) {
            code.append(CODE_ALPHABET[RANDOM.nextInt(CODE_ALPHABET.length)]);
        }
        return code.toString();
    }

    /** Typed by a person, so case and stray spaces are not the student's problem. */
    public static String normalizeJoinCode(String code) {
        return code == null ? "" : code.trim().replace(" ", "").toUpperCase(Locale.ROOT);
    }

    public static String requireName(String name) {
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty() || trimmed.length() > 200) {
            throw new IllegalArgumentException("A class name must be between 1 and 200 characters.");
        }
        return trimmed;
    }

    public void rename(String name) {
        this.name = requireName(name);
    }

    /**
     * Replaces the code, for when one has escaped the room it was meant for.
     * Students already in the class stay in it: the code is the door, not the
     * membership.
     */
    public void rotateJoinCode(String joinCode) {
        this.joinCode = joinCode;
    }

    /** Keeps the results and stops taking new students. */
    public void archive() {
        this.archived = true;
    }

    public void reopen() {
        this.archived = false;
    }

    public boolean isOwnedBy(UUID candidateTeacherId) {
        return teacherId != null && teacherId.equals(candidateTeacherId);
    }

    @Override
    public UUID getId() {
        return id;
    }

    public String getJoinCode() {
        return joinCode;
    }

    public String getName() {
        return name;
    }

    public UUID getTeacherId() {
        return teacherId;
    }

    public boolean isArchived() {
        return archived;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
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
