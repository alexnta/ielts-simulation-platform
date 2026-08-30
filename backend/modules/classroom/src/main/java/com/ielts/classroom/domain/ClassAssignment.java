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

/**
 * A paper set for a class.
 *
 * <p>It names an exam version, not an exam, because a version is what a student
 * actually sits and what their attempt references. And it is a row here rather
 * than a column over in Catalog: assigning is something a class does, not an
 * edit to content that other classes and finished attempts share.
 */
@Entity
@Table(name = "class_assignments", schema = "classroom")
public class ClassAssignment {

    @Embeddable
    public static class Key implements Serializable {

        @Column(name = "class_id", nullable = false)
        private UUID classId;

        @Column(name = "exam_version_id", nullable = false)
        private UUID examVersionId;

        protected Key() {
        }

        public Key(UUID classId, UUID examVersionId) {
            this.classId = classId;
            this.examVersionId = examVersionId;
        }

        public UUID getClassId() {
            return classId;
        }

        public UUID getExamVersionId() {
            return examVersionId;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Key key
                    && Objects.equals(classId, key.classId)
                    && Objects.equals(examVersionId, key.examVersionId);
        }

        @Override
        public int hashCode() {
            return Objects.hash(classId, examVersionId);
        }
    }

    @EmbeddedId
    private Key key;

    @Column(name = "exam_id", nullable = false)
    private UUID examId;

    @Column(name = "assigned_at", nullable = false)
    private OffsetDateTime assignedAt = OffsetDateTime.now(ZoneOffset.UTC);

    @Column(name = "assigned_by", nullable = false)
    private UUID assignedBy;

    protected ClassAssignment() {
    }

    public ClassAssignment(UUID classId, UUID examId, UUID examVersionId, UUID assignedBy) {
        this.key = new Key(classId, examVersionId);
        this.examId = examId;
        this.assignedBy = assignedBy;
    }

    public UUID getClassId() {
        return key.getClassId();
    }

    public UUID getExamVersionId() {
        return key.getExamVersionId();
    }

    public UUID getExamId() {
        return examId;
    }

    public OffsetDateTime getAssignedAt() {
        return assignedAt;
    }

    public UUID getAssignedBy() {
        return assignedBy;
    }
}
