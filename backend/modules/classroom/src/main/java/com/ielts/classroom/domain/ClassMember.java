package com.ielts.classroom.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.UUID;

/** One typed actor in one class. Role is class-scoped, never a global account role. */
@Entity
@Table(name = "class_members", schema = "classroom")
public class ClassMember {

    public static final String CANDIDATE = "Candidate";
    public static final String STAFF = "Staff";
    public static final String OWNER = "Owner";
    public static final String TEACHER = "Teacher";
    public static final String STUDENT = "Student";

    @Embeddable
    public static class Key implements Serializable {

        @Column(name = "class_id", nullable = false)
        private UUID classId;

        @Column(name = "actor_kind", nullable = false, length = 20)
        private String actorKind;

        @Column(name = "actor_id", nullable = false)
        private UUID actorId;

        protected Key() {
        }

        public Key(UUID classId, String actorKind, UUID actorId) {
            this.classId = classId;
            this.actorKind = requireKind(actorKind);
            this.actorId = Objects.requireNonNull(actorId, "actorId");
        }

        public UUID getClassId() {
            return classId;
        }

        public String getActorKind() {
            return actorKind;
        }

        public UUID getActorId() {
            return actorId;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Key key
                    && Objects.equals(classId, key.classId)
                    && Objects.equals(actorKind, key.actorKind)
                    && Objects.equals(actorId, key.actorId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(classId, actorKind, actorId);
        }
    }

    @EmbeddedId
    private Key key;

    /** Legacy candidate-student column retained for old joins and indexes; role authority is typed key+role. */
    @Column(name = "candidate_id")
    private UUID candidateId;

    @Column(name = "role", nullable = false, length = 20)
    private String role;

    @Column(name = "joined_at", nullable = false)
    private OffsetDateTime joinedAt = OffsetDateTime.now(ZoneOffset.UTC);

    protected ClassMember() {
    }

    public ClassMember(UUID classId, String actorKind, UUID actorId, String role) {
        this.key = new Key(classId, actorKind, actorId);
        this.role = requireRole(role);
        this.candidateId = CANDIDATE.equals(this.key.getActorKind()) && STUDENT.equals(this.role) ? actorId : null;
    }

    /** Legacy constructor: a candidate joins as student. */
    public ClassMember(UUID classId, UUID candidateId) {
        this(classId, CANDIDATE, candidateId, STUDENT);
    }

    public UUID getClassId() {
        return key.getClassId();
    }

    public String getActorKind() {
        return key.getActorKind();
    }

    public UUID getActorId() {
        return key.getActorId();
    }

    public UUID getCandidateId() {
        return candidateId;
    }

    public String getRole() {
        return role;
    }

    public OffsetDateTime getJoinedAt() {
        return joinedAt;
    }

    public boolean isOwner() {
        return OWNER.equals(role);
    }

    public boolean canTeach() {
        return OWNER.equals(role) || TEACHER.equals(role);
    }

    public void changeRole(String role) {
        String next = requireRole(role);
        if (OWNER.equals(this.role) && !OWNER.equals(next)) {
            throw new IllegalArgumentException("The class owner cannot be demoted.");
        }
        this.role = next;
        this.candidateId = CANDIDATE.equals(getActorKind()) && STUDENT.equals(next) ? getActorId() : null;
    }

    public static String requireKind(String value) {
        if (CANDIDATE.equals(value) || STAFF.equals(value)) {
            return value;
        }
        throw new IllegalArgumentException("Actor kind must be Candidate or Staff.");
    }

    public static String requireRole(String value) {
        if (OWNER.equals(value) || TEACHER.equals(value) || STUDENT.equals(value)) {
            return value;
        }
        throw new IllegalArgumentException("Class role must be Owner, Teacher or Student.");
    }
}
