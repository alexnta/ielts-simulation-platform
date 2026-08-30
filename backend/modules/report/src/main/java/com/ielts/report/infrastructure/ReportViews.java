package com.ielts.report.infrastructure;

import com.ielts.contracts.ScoringContracts.GradedQuestionOutcomeV1;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

public final class ReportViews {

    private ReportViews() {
    }

    /**
     * The candidate-facing report. Objective fields keep the names they have always
     * had; {@code writing} stays null until a marker has finished every task.
     */
    public record AttemptReportResponse(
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
            /** Null for a result graded before the answer-equivalence rules were versioned. */
            Integer answerEquivalenceVersion,
            OffsetDateTime gradedAtUtc,
            List<GradedQuestionOutcomeV1> questions,
            JsonNode writing) {
    }

    public record PdfJobView(
            UUID jobId,
            UUID attemptId,
            String status,
            OffsetDateTime createdAtUtc,
            OffsetDateTime completedAtUtc,
            String error) {
    }
}
