package com.ielts.scoring.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.domain.Persistable;

/** The objective result for one attempt. Keyed by the attempt, so regrading replaces it. */
@Entity
@Table(name = "graded_attempts", schema = "scoring")
public class GradedAttempt implements Persistable<UUID> {

    @Transient
    private boolean newRecord;

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "exam_id", nullable = false)
    private UUID examId;

    @Column(name = "exam_version_id", nullable = false)
    private UUID examVersionId;

    @Column(name = "section_type", nullable = false, length = 32)
    private String sectionType;

    @Column(name = "content_hash", nullable = false, length = 128)
    private String contentHash;

    @Column(name = "correct_count", nullable = false)
    private int correctCount;

    @Column(name = "objective_question_count", nullable = false)
    private int objectiveQuestionCount;

    @Column(name = "answered_count", nullable = false)
    private int answeredCount;

    @Column(name = "band")
    private BigDecimal band;

    @Column(name = "band_conversion_version", nullable = false)
    private int bandConversionVersion;

    @Column(name = "is_band_provisional", nullable = false)
    private boolean bandProvisional;

    @Column(name = "graded_at_utc", nullable = false)
    private OffsetDateTime gradedAtUtc;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "result_json", nullable = false)
    private String resultJson = "{}";

    protected GradedAttempt() {
    }

    public GradedAttempt(
            UUID attemptId,
            UUID examId,
            UUID examVersionId,
            String sectionType,
            String contentHash,
            int correctCount,
            int objectiveQuestionCount,
            int answeredCount,
            BigDecimal band,
            int bandConversionVersion,
            boolean bandProvisional,
            OffsetDateTime gradedAtUtc,
            String resultJson) {
        this.id = attemptId;
        this.newRecord = true;
        this.examId = examId;
        this.examVersionId = examVersionId;
        this.sectionType = sectionType;
        this.contentHash = contentHash;
        this.correctCount = correctCount;
        this.objectiveQuestionCount = objectiveQuestionCount;
        this.answeredCount = answeredCount;
        this.band = band;
        this.bandConversionVersion = bandConversionVersion;
        this.bandProvisional = bandProvisional;
        this.gradedAtUtc = gradedAtUtc;
        this.resultJson = resultJson;
    }

    @Override
    public UUID getId() {
        return id;
    }

    public BigDecimal getBand() {
        return band;
    }

    public OffsetDateTime getGradedAtUtc() {
        return gradedAtUtc;
    }

    public String getResultJson() {
        return resultJson;
    }

    public void update(
            int correctCount,
            int objectiveQuestionCount,
            int answeredCount,
            BigDecimal band,
            int bandConversionVersion,
            boolean bandProvisional,
            OffsetDateTime gradedAtUtc,
            String resultJson) {
        this.correctCount = correctCount;
        this.objectiveQuestionCount = objectiveQuestionCount;
        this.answeredCount = answeredCount;
        this.band = band;
        this.bandConversionVersion = bandConversionVersion;
        this.bandProvisional = bandProvisional;
        this.gradedAtUtc = gradedAtUtc;
        this.resultJson = resultJson;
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
