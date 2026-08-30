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

/** One student in one class. The pair is the identity: joining twice is joining once. */
@Entity
@Table(name = "class_members", schema = "classroom")
public class ClassMember {

    @Embeddable
    public static class Key implements Serializable {

        @Column(name = "class_id", nullable = false)
        private UUID classId;

        @Column(name = "candidate_id", nullable = false)
        private UUID candidateId;

        protected Key() {
        }

        public Key(UUID classId, UUID candidateId) {
            this.classId = classId;
            this.candidateId = candidateId;
        }

        public UUID getClassId() {
            return classId;
        }

        public UUID getCandidateId() {
            return candidateId;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Key key
                    && Objects.equals(classId, key.classId)
                    && Objects.equals(candidateId, key.candidateId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(classId, candidateId);
        }
    }

    @EmbeddedId
    private Key key;

    @Column(name = "joined_at", nullable = false)
    private OffsetDateTime joinedAt = OffsetDateTime.now(ZoneOffset.UTC);

    protected ClassMember() {
    }

    public ClassMember(UUID classId, UUID candidateId) {
        this.key = new Key(classId, candidateId);
    }

    public UUID getClassId() {
        return key.getClassId();
    }

    public UUID getCandidateId() {
        return key.getCandidateId();
    }

    public OffsetDateTime getJoinedAt() {
        return joinedAt;
    }
}
