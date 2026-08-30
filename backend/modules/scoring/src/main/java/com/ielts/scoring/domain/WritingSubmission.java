package com.ielts.scoring.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/**
 * One Writing task, awaiting or holding a human mark. Essays are never scored
 * automatically, so a submission starts as pending and only carries a band once
 * a marker saves one.
 */
@Entity
@Table(name = "writing_submissions", schema = "scoring")
public class WritingSubmission implements Persistable<UUID> {

    private static final BigDecimal TWO = new BigDecimal("2");
    private static final BigDecimal MAX_BAND = new BigDecimal("9");
    private static final BigDecimal HALF = new BigDecimal("0.5");

    @Transient
    private boolean newRecord;

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "attempt_id", nullable = false)
    private UUID attemptId;

    @Column(name = "exam_id", nullable = false)
    private UUID examId;

    @Column(name = "exam_version_id", nullable = false)
    private UUID examVersionId;

    @Column(name = "question_id", nullable = false)
    private UUID questionId;

    @Column(name = "task_number", nullable = false)
    private int taskNumber;

    @Column(name = "essay_text", nullable = false, columnDefinition = "text")
    private String essayText;

    @Column(name = "word_count", nullable = false)
    private int wordCount;

    @Column(name = "submitted_at_utc", nullable = false)
    private OffsetDateTime submittedAtUtc;

    @Convert(converter = ScoringEnumConverters.WritingMarkingStatusConverter.class)
    @Column(name = "status", nullable = false, length = 32)
    private WritingMarkingStatus status;

    @Convert(converter = ScoringEnumConverters.WritingMarkingModeConverter.class)
    @Column(name = "mode", length = 32)
    private WritingMarkingMode mode;

    @Column(name = "task_achievement")
    private BigDecimal taskAchievement;

    @Column(name = "coherence_cohesion")
    private BigDecimal coherenceCohesion;

    @Column(name = "lexical_resource")
    private BigDecimal lexicalResource;

    @Column(name = "grammatical_range")
    private BigDecimal grammaticalRange;

    @Column(name = "overall_band")
    private BigDecimal overallBand;

    @Column(name = "feedback", length = 4000)
    private String feedback;

    /**
     * Per-criterion comments as a small JSON object, alongside the overall one.
     * Null when the marker wrote none, which is not the same as four blanks.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "criterion_feedback_json")
    private String criterionFeedbackJson;

    @Column(name = "marked_by", length = 256)
    private String markedBy;

    @Column(name = "marked_at_utc")
    private OffsetDateTime markedAtUtc;

    protected WritingSubmission() {
    }

    public WritingSubmission(
            UUID id,
            UUID attemptId,
            UUID examId,
            UUID examVersionId,
            UUID questionId,
            int taskNumber,
            String essayText,
            int wordCount,
            OffsetDateTime submittedAtUtc) {
        this.id = id;
        this.newRecord = true;
        this.attemptId = attemptId;
        this.examId = examId;
        this.examVersionId = examVersionId;
        this.questionId = questionId;
        this.taskNumber = taskNumber;
        this.essayText = essayText;
        this.wordCount = wordCount;
        this.submittedAtUtc = submittedAtUtc;
        this.status = WritingMarkingStatus.PENDING_REVIEW;
    }

    /** Records a mark from the four criteria; the overall band is the rounded average. */
    public void markByCriteria(
            BigDecimal taskAchievement,
            BigDecimal coherenceCohesion,
            BigDecimal lexicalResource,
            BigDecimal grammaticalRange,
            String feedback,
            String criterionFeedbackJson,
            String markedBy,
            OffsetDateTime now) {
        requireBand(taskAchievement, "taskAchievement");
        requireBand(coherenceCohesion, "coherenceCohesion");
        requireBand(lexicalResource, "lexicalResource");
        requireBand(grammaticalRange, "grammaticalRange");

        this.mode = WritingMarkingMode.CRITERIA;
        this.taskAchievement = taskAchievement;
        this.coherenceCohesion = coherenceCohesion;
        this.lexicalResource = lexicalResource;
        this.grammaticalRange = grammaticalRange;
        BigDecimal average = taskAchievement.add(coherenceCohesion).add(lexicalResource).add(grammaticalRange)
                .divide(new BigDecimal("4"), 10, RoundingMode.HALF_UP);
        this.overallBand = roundToHalfBand(average);
        this.criterionFeedbackJson = criterionFeedbackJson;
        apply(feedback, markedBy, now);
    }

    /**
     * Records a single overall band without the criteria breakdown.
     *
     * <p>This clears any per-criterion comments: they describe four bands that
     * are no longer being given, and leaving them would show a candidate advice
     * about a breakdown their result does not have.
     */
    public void markOverall(BigDecimal overallBand, String feedback, String markedBy, OffsetDateTime now) {
        this.criterionFeedbackJson = null;
        requireBand(overallBand, "overallBand");
        this.mode = WritingMarkingMode.OVERALL;
        this.taskAchievement = null;
        this.coherenceCohesion = null;
        this.lexicalResource = null;
        this.grammaticalRange = null;
        this.overallBand = overallBand;
        apply(feedback, markedBy, now);
    }

    private void apply(String feedback, String markedBy, OffsetDateTime now) {
        if (markedBy == null || markedBy.isBlank()) {
            throw new IllegalArgumentException("markedBy must not be blank");
        }
        this.feedback = feedback == null || feedback.isBlank() ? null : feedback.trim();
        this.markedBy = markedBy;
        this.markedAtUtc = now;
        this.status = WritingMarkingStatus.MARKED;
    }

    /**
     * IELTS reports Writing to the nearest half band, rounding a midpoint upward:
     * an average ending in .25 becomes .5, and one ending in .75 becomes the next
     * whole band.
     */
    public static BigDecimal roundToHalfBand(BigDecimal average) {
        // Divided without a forced scale, so a whole band stays "7" rather than
        // becoming "7.0": the band travels in a stored document that is handed to
        // the client verbatim, and the spelling is part of that contract.
        return average.multiply(TWO).setScale(0, RoundingMode.HALF_UP).divide(TWO);
    }

    private static void requireBand(BigDecimal band, String name) {
        if (band == null
                || band.signum() < 0
                || band.compareTo(MAX_BAND) > 0
                || band.remainder(HALF).compareTo(BigDecimal.ZERO) != 0) {
            throw new IllegalArgumentException(
                    "A band must be between 0 and 9 in half-band steps. (Parameter '" + name + "')");
        }
    }

    @Override
    public UUID getId() {
        return id;
    }

    public UUID getAttemptId() {
        return attemptId;
    }

    public UUID getExamId() {
        return examId;
    }

    public UUID getExamVersionId() {
        return examVersionId;
    }

    public UUID getQuestionId() {
        return questionId;
    }

    public int getTaskNumber() {
        return taskNumber;
    }

    public String getEssayText() {
        return essayText;
    }

    public int getWordCount() {
        return wordCount;
    }

    public OffsetDateTime getSubmittedAtUtc() {
        return submittedAtUtc;
    }

    public WritingMarkingStatus getStatus() {
        return status;
    }

    public WritingMarkingMode getMode() {
        return mode;
    }

    public BigDecimal getTaskAchievement() {
        return taskAchievement;
    }

    public BigDecimal getCoherenceCohesion() {
        return coherenceCohesion;
    }

    public BigDecimal getLexicalResource() {
        return lexicalResource;
    }

    public BigDecimal getGrammaticalRange() {
        return grammaticalRange;
    }

    public BigDecimal getOverallBand() {
        return overallBand;
    }

    public String getCriterionFeedbackJson() {
        return criterionFeedbackJson;
    }

    public String getFeedback() {
        return feedback;
    }

    public String getMarkedBy() {
        return markedBy;
    }

    public OffsetDateTime getMarkedAtUtc() {
        return markedAtUtc;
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
