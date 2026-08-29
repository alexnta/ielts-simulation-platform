package com.ielts.scoring.infrastructure;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class WritingMarkingViews {

    private WritingMarkingViews() {
    }

    public record WritingQueueItem(
            UUID id,
            UUID attemptId,
            UUID examId,
            UUID examVersionId,
            UUID questionId,
            int taskNumber,
            int wordCount,
            OffsetDateTime submittedAtUtc,
            String status,
            BigDecimal overallBand,
            OffsetDateTime markedAtUtc,
            String markedBy) {
    }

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
            OffsetDateTime markedAtUtc) {
    }

    /** Either four criteria bands, or one overall band. The caller picks the mode. */
    public record WritingMarkCommand(
            String mode,
            BigDecimal taskAchievement,
            BigDecimal coherenceCohesion,
            BigDecimal lexicalResource,
            BigDecimal grammaticalRange,
            BigDecimal overallBand,
            String feedback) {
    }

    public record WritingMarkResult(String outcome, WritingSubmissionDetails submission, List<String> errors) {
    }
}
