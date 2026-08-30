package com.ielts.scoring.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/**
 * A marker's note against a piece of an essay.
 *
 * <p>Anchored by the quoted text and a little either side rather than by a
 * character offset, for the same reason the candidate's own highlights are: an
 * offset is only meaningful against one exact rendering, and the note has to
 * survive the essay being displayed somewhere else.
 */
@Entity
@Table(name = "writing_annotations", schema = "scoring")
public class WritingAnnotation implements Persistable<UUID> {

    @Transient
    private boolean newRecord;

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "writing_submission_id", nullable = false)
    private UUID writingSubmissionId;

    @Column(name = "quote", nullable = false, columnDefinition = "text")
    private String quote;

    @Column(name = "prefix", nullable = false, columnDefinition = "text")
    private String prefix;

    @Column(name = "suffix", nullable = false, columnDefinition = "text")
    private String suffix;

    @Column(name = "comment", nullable = false, columnDefinition = "text")
    private String comment;

    @Column(name = "created_by", nullable = false, length = 256)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    protected WritingAnnotation() {
    }

    public WritingAnnotation(
            UUID id,
            UUID writingSubmissionId,
            String quote,
            String prefix,
            String suffix,
            String comment,
            String createdBy,
            OffsetDateTime createdAt) {
        if (quote == null || quote.isBlank()) {
            throw new IllegalArgumentException("An annotation must quote some of the essay.");
        }
        if (comment == null || comment.isBlank()) {
            throw new IllegalArgumentException("An annotation must say something.");
        }

        this.id = id;
        this.newRecord = true;
        this.writingSubmissionId = writingSubmissionId;
        this.quote = quote;
        this.prefix = prefix == null ? "" : prefix;
        this.suffix = suffix == null ? "" : suffix;
        this.comment = comment.trim();
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }

    @Override
    public UUID getId() {
        return id;
    }

    @Override
    public boolean isNew() {
        return newRecord;
    }

    public UUID getWritingSubmissionId() {
        return writingSubmissionId;
    }

    public String getQuote() {
        return quote;
    }

    public String getPrefix() {
        return prefix;
    }

    public String getSuffix() {
        return suffix;
    }

    public String getComment() {
        return comment;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
