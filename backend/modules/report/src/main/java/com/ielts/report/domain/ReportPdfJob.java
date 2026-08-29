package com.ielts.report.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

@Entity
@Table(name = "pdf_jobs", schema = "report")
public class ReportPdfJob implements Persistable<UUID> {

    private static final int MAX_ERROR_LENGTH = 2000;

    @Transient
    private boolean newRecord;

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "attempt_id", nullable = false)
    private UUID attemptId;

    @Convert(converter = ReportPdfJobStatusConverter.class)
    @Column(name = "status", nullable = false)
    private ReportPdfJobStatus status;

    @Column(name = "created_at_utc", nullable = false)
    private OffsetDateTime createdAtUtc;

    @Column(name = "started_at_utc")
    private OffsetDateTime startedAtUtc;

    @Column(name = "completed_at_utc")
    private OffsetDateTime completedAtUtc;

    @Column(name = "error", length = 2000)
    private String error;

    @Column(name = "pdf")
    private byte[] pdf;

    protected ReportPdfJob() {
    }

    public ReportPdfJob(UUID id, UUID attemptId, OffsetDateTime createdAtUtc) {
        this.id = id;
        this.newRecord = true;
        this.attemptId = attemptId;
        this.status = ReportPdfJobStatus.PENDING;
        this.createdAtUtc = createdAtUtc;
    }

    @Override
    public UUID getId() {
        return id;
    }

    public UUID getAttemptId() {
        return attemptId;
    }

    public ReportPdfJobStatus getStatus() {
        return status;
    }

    public OffsetDateTime getCreatedAtUtc() {
        return createdAtUtc;
    }

    public OffsetDateTime getCompletedAtUtc() {
        return completedAtUtc;
    }

    public String getError() {
        return error;
    }

    public byte[] getPdf() {
        return pdf;
    }

    public void start(OffsetDateTime now) {
        this.status = ReportPdfJobStatus.RUNNING;
        this.startedAtUtc = now;
    }

    public void complete(OffsetDateTime now, byte[] pdf) {
        this.status = ReportPdfJobStatus.COMPLETED;
        this.completedAtUtc = now;
        this.pdf = pdf;
        this.error = null;
    }

    public void fail(OffsetDateTime now, String error) {
        this.status = ReportPdfJobStatus.FAILED;
        this.completedAtUtc = now;
        // Keeps the tail, which is where the cause usually is.
        this.error = error.length() <= MAX_ERROR_LENGTH
                ? error
                : error.substring(error.length() - MAX_ERROR_LENGTH);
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
