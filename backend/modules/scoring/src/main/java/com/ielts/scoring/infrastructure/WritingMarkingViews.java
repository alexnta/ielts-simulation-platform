package com.ielts.scoring.infrastructure;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class WritingMarkingViews {

    private WritingMarkingViews() {
    }

    /** One essay in the queue: the unit a marker actually gives a band to. */
    public record WritingQueueTask(
            UUID id,
            int taskNumber,
            int wordCount,
            OffsetDateTime submittedAtUtc,
            String status,
            BigDecimal overallBand,
            OffsetDateTime markedAtUtc,
            String markedBy) {
    }

    /** One exam that has at least one Writing submission visible to this marker. */
    public record WritingQueueExamOption(UUID id, String label) {
    }

    /**
     * One server-selected page of Writing sittings. Page is zero-based.
     *
     * <p>{@code examOptions} is a facet over all visible Writing submissions for
     * the current marker. It deliberately ignores page, status, exam and search
     * filters so the narrowing dropdown remains complete while a marker pages or
     * searches.
     */
    public record WritingQueuePage(
            List<WritingQueueAttempt> attempts,
            int page,
            int size,
            long totalCount,
            List<WritingQueueExamOption> examOptions) {
    }

    /**
     * The queue groups by attempt rather than by essay, because that is the unit
     * of work: Task 2 is weighted double against Task 1, and the candidate is
     * shown a Writing band only once both are marked. Two loose rows invited a
     * marker to give Task 2 a band without knowing what they had just given
     * Task 1.
     *
     * <p>{@code candidateName} and {@code candidateEmail} are null for a walk-in
     * sitting nobody signed in for. That is a real state, not missing data.
     */
    public record WritingQueueAttempt(
            UUID attemptId,
            UUID examId,
            UUID examVersionId,
            String examCode,
            String examName,
            UUID candidateId,
            String candidateName,
            String candidateEmail,
            OffsetDateTime submittedAtUtc,
            String status,
            int taskCount,
            int markedTaskCount,
            List<WritingQueueTask> tasks) {
    }

    /**
     * One essay opened for marking, with the context the marker needs around it:
     * which exam it belongs to, who wrote it, and how the attempt's other task
     * stands.
     *
     * @param attemptTasks every task of this attempt, so the marker can see the
     *                     sibling's band while giving this one
     */
    public record WritingSubmissionDetails(
            UUID id,
            UUID attemptId,
            UUID examId,
            UUID examVersionId,
            UUID questionId,
            int taskNumber,
            String essayText,
            int wordCount,
            OffsetDateTime submittedAtUtc,
            String status,
            String mode,
            BigDecimal taskAchievement,
            BigDecimal coherenceCohesion,
            BigDecimal lexicalResource,
            BigDecimal grammaticalRange,
            BigDecimal overallBand,
            String feedback,
            String markedBy,
            OffsetDateTime markedAtUtc,
            String examCode,
            String examName,
            UUID candidateId,
            String candidateName,
            String candidateEmail,
            List<WritingQueueTask> attemptTasks,
            CriterionFeedback criterionFeedback,
            List<WritingAnnotationView> annotations) {
    }

    /**
     * A marker's note against a quoted piece of the essay. The quote and its
     * surroundings are the anchor; there is no character offset, because one
     * would only be meaningful against a single exact rendering.
     */
    public record WritingAnnotationView(
            UUID id,
            String quote,
            String prefix,
            String suffix,
            String comment,
            String createdBy,
            OffsetDateTime createdAt) {
    }

    public record WritingAnnotationCommand(String quote, String prefix, String suffix, String comment) {
    }

    /**
     * One comment per criterion. All four are optional: a marker who has nothing
     * to say about grammar should not be made to write something.
     */
    public record CriterionFeedback(
            String taskAchievement,
            String coherenceCohesion,
            String lexicalResource,
            String grammaticalRange) {

        public boolean isEmpty() {
            return isBlank(taskAchievement) && isBlank(coherenceCohesion)
                    && isBlank(lexicalResource) && isBlank(grammaticalRange);
        }

        private static boolean isBlank(String value) {
            return value == null || value.isBlank();
        }
    }

    /** Either four criteria bands, or one overall band. The caller picks the mode. */
    public record WritingMarkCommand(
            String mode,
            BigDecimal taskAchievement,
            BigDecimal coherenceCohesion,
            BigDecimal lexicalResource,
            BigDecimal grammaticalRange,
            BigDecimal overallBand,
            String feedback,
            CriterionFeedback criterionFeedback) {
    }

    public record WritingMarkResult(String outcome, WritingSubmissionDetails submission, List<String> errors) {
    }
}
