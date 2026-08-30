package com.ielts.report.domain;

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

/** The candidate's read model for one attempt: what they scored and how. */
@Entity
@Table(name = "attempt_reports", schema = "report")
public class AttemptReport implements Persistable<UUID> {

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

    /** Null for a report graded before the answer-equivalence rules were versioned. */
    @Column(name = "answer_equivalence_version")
    private Integer answerEquivalenceVersion;

    @Column(name = "is_band_provisional", nullable = false)
    private boolean bandProvisional;

    @Column(name = "graded_at_utc", nullable = false)
    private OffsetDateTime gradedAtUtc;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "result_json", nullable = false)
    private String resultJson = "{}";

    /** Human Writing marks, set only once every task of the attempt has been marked. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "writing_mark_json")
    private String writingMarkJson;

    protected AttemptReport() {
    }

    public AttemptReport(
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
            Integer answerEquivalenceVersion,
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
        this.answerEquivalenceVersion = answerEquivalenceVersion;
        this.bandProvisional = bandProvisional;
        this.gradedAtUtc = gradedAtUtc;
        this.resultJson = resultJson;
    }

    @Override
    public UUID getId() {
        return id;
    }

    /**
     * The headline figures, for a listing that shows many reports at once - a
     * class register, rather than one candidate's own result page, which is
     * rendered from {@code resultJson}. Deliberately not the per-question
     * outcomes: those belong to the person who sat the paper.
     */
    public BigDecimal getBand() {
        return band;
    }

    public boolean isBandProvisional() {
        return bandProvisional;
    }

    public int getCorrectCount() {
        return correctCount;
    }

    public int getObjectiveQuestionCount() {
        return objectiveQuestionCount;
    }

    public OffsetDateTime getGradedAtUtc() {
        return gradedAtUtc;
    }

    public String getResultJson() {
        return resultJson;
    }

    public String getWritingMarkJson() {
        return writingMarkJson;
    }

    public void setWritingMark(String writingMarkJson) {
        this.writingMarkJson = writingMarkJson;
    }

    public void update(
            int correctCount,
            int objectiveQuestionCount,
            int answeredCount,
            BigDecimal band,
            int bandConversionVersion,
            Integer answerEquivalenceVersion,
            boolean bandProvisional,
            OffsetDateTime gradedAtUtc,
            String resultJson) {
        this.correctCount = correctCount;
        this.objectiveQuestionCount = objectiveQuestionCount;
        this.answeredCount = answeredCount;
        this.band = band;
        this.bandConversionVersion = bandConversionVersion;
        this.answerEquivalenceVersion = answerEquivalenceVersion;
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
