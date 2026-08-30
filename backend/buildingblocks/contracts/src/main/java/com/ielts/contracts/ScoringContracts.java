package com.ielts.contracts;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** The payloads that carry a sitting from submission through grading to a report. */
public final class ScoringContracts {

    private ScoringContracts() {
    }

    /** What Attempt hands over on submit: the answers, and what they were given against. */
    public record AttemptSubmissionSnapshotV1(
            int schemaVersion,
            UUID attemptId,
            UUID examId,
            UUID examVersionId,
            String contentHash,
            String sectionType,
            OffsetDateTime submittedAtUtc,
            Map<String, JsonNode> answers,
            Map<String, Boolean> reviewFlags,
            long lastAcceptedSequence) {
    }

    public record GradedQuestionOutcomeV1(
            UUID questionId,
            int number,
            String type,
            boolean answered,
            Boolean isCorrect,
            String outcome) {
    }

    public record GradedAttemptResultV1(
            int schemaVersion,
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
            boolean isBandProvisional,
            /**
             * Which answer-equivalence rules marked this paper. Null for a result
             * graded before the rules were versioned, which is the truth about
             * those results rather than a default standing in for it.
             *
             * <p>Optional, and {@code schemaVersion} deliberately stays 1: the
             * consumer gate is an equality check, so bumping it would dead-letter
             * every graded event still sitting in the outbox at deploy time and
             * lose those candidates their reports. An added optional field is
             * compatible in both directions and costs nobody anything.
             */
            Integer answerEquivalenceVersion,
            OffsetDateTime gradedAtUtc,
            List<GradedQuestionOutcomeV1> questions) {
    }

    /**
     * A marker's note against a quoted piece of the essay, as the candidate sees
     * it. Deliberately less than the console holds: no id, and no anchor context,
     * because nothing downstream re-locates the quote in the text.
     */
    public record WritingAnnotationV1(String quote, String comment) {
    }

    /**
     * Comments the marker wrote against individual criteria. Null when they wrote
     * none, and always null for a mark given as a single overall band, which has
     * no four-way breakdown for them to describe.
     */
    public record WritingCriterionFeedbackV1(
            String taskAchievement,
            String coherenceCohesion,
            String lexicalResource,
            String grammaticalRange) {
    }

    /**
     * <p>{@code criterionFeedback} and {@code annotations} were added after the
     * first marks were published. They stay inside V1 rather than forcing a V2
     * because both are additive and optional: a payload written before they
     * existed reads back with them null, and a consumer that ignores them behaves
     * exactly as it did. Feedback the candidate cannot read is not feedback, and
     * a version bump would have meant no existing report ever showed it.
     */
    public record WritingTaskMarkV1(
            UUID questionId,
            int taskNumber,
            int wordCount,
            String mode,
            BigDecimal taskAchievement,
            BigDecimal coherenceCohesion,
            BigDecimal lexicalResource,
            BigDecimal grammaticalRange,
            BigDecimal overallBand,
            String feedback,
            OffsetDateTime markedAtUtc,
            WritingCriterionFeedbackV1 criterionFeedback,
            List<WritingAnnotationV1> annotations) {
    }

    /**
     * Published once every Writing task of an attempt has been marked by a person.
     * Writing is never scored automatically, so this is the only source of a
     * Writing band.
     */
    public record WritingMarkedEventV1(
            UUID eventId,
            String eventType,
            int schemaVersion,
            OffsetDateTime occurredAtUtc,
            UUID correlationId,
            UUID causationId,
            UUID aggregateId,
            UUID attemptId,
            BigDecimal overallBand,
            List<WritingTaskMarkV1> tasks) {
    }
}
