package com.ielts.catalog.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "exam_versions", schema = "catalog")
public class ExamVersion {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "exam_id", nullable = false, insertable = false, updatable = false)
    private UUID examId;

    @Column(name = "version_number", nullable = false)
    private int versionNumber;

    @Column(name = "status", nullable = false, length = 32)
    private ExamVersionStatus status;

    @Column(name = "content_hash", nullable = false, length = 128)
    private String contentHash = "";

    @Column(name = "published_at")
    private OffsetDateTime publishedAt;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now(ZoneOffset.UTC);

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "exam_id", nullable = false)
    private Exam exam;

    @OneToMany(mappedBy = "examVersion", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Section> sections = new ArrayList<>();

    protected ExamVersion() {
    }

    public ExamVersion(
            UUID id,
            Exam exam,
            int versionNumber,
            ExamVersionStatus status,
            String contentHash,
            OffsetDateTime publishedAt) {
        this.id = id;
        this.exam = exam;
        this.examId = exam.getId();
        this.versionNumber = versionNumber;
        this.status = status;
        this.contentHash = contentHash;
        this.publishedAt = publishedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getExamId() {
        return examId;
    }

    public int getVersionNumber() {
        return versionNumber;
    }

    public ExamVersionStatus getStatus() {
        return status;
    }

    public String getContentHash() {
        return contentHash;
    }

    public OffsetDateTime getPublishedAt() {
        return publishedAt;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public Exam getExam() {
        return exam;
    }

    public List<Section> getSections() {
        return sections;
    }

    /** Publishing twice is a no-op rather than an error: the call is idempotent. */
    public void publish(OffsetDateTime publishedAt) {
        if (status == ExamVersionStatus.PUBLISHED) {
            return;
        }

        this.status = ExamVersionStatus.PUBLISHED;
        this.publishedAt = publishedAt;
    }

    /**
     * A published version is immutable, because attempts reference it by hash: if
     * the content behind a hash could change, a sitting could be graded against
     * material the candidate never saw.
     */
    public void setContentHash(String contentHash) {
        if (status == ExamVersionStatus.PUBLISHED && this.contentHash != null && !this.contentHash.isEmpty()) {
            throw new IllegalStateException("A published exam version cannot change its content hash.");
        }

        this.contentHash = contentHash;
    }
}
