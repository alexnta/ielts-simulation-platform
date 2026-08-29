package com.ielts.attempt.infrastructure;

import com.ielts.attempt.domain.AttemptMutations.AnswerMutation;
import com.ielts.attempt.domain.AttemptMutations.ReviewMutation;
import com.ielts.contracts.CatalogExamSnapshot.PublishedExamSnapshot;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

public final class AttemptViews {

    private AttemptViews() {
    }

    public record CreateAttemptCommand(
            UUID examId, UUID examVersionId, String candidateName, String sectionType, UUID candidateId) {
    }

    /**
     * One line of a candidate's history. Deliberately not the score: the report
     * is the Report module's to give, and this stays a list of what was sat.
     */
    public record AttemptHistoryEntry(
            UUID attemptId,
            UUID examId,
            UUID examVersionId,
            String sectionType,
            String status,
            OffsetDateTime createdAt,
            OffsetDateTime startedAtUtc,
            OffsetDateTime submittedAtUtc,
            UUID testSessionId) {
    }

    public record SaveAnswersCommand(
            String clientInstanceId,
            long sequence,
            List<AnswerMutation> answerMutations,
            List<ReviewMutation> reviewMutations) {
    }

    /**
     * {@code durableState} tells a client whether its batch is in the write-behind
     * buffer ("Buffered") or already committed to PostgreSQL ("Persisted").
     */
    public record AnswerBatchResult(
            boolean accepted,
            String outcome,
            String status,
            long acceptedSequence,
            String durableState) {

        public AnswerBatchResult(boolean accepted, String outcome, String status, long acceptedSequence) {
            this(accepted, outcome, status, acceptedSequence, "Persisted");
        }
    }

    public record SubmitAttemptCommand(String idempotencyKey) {
    }

    public record SubmitAttemptResult(
            String outcome,
            String status,
            OffsetDateTime submittedAtUtc,
            long acceptedSequence) {
    }

    /**
     * What the candidate's page renders. {@code serverNowUtc} travels with it so the
     * countdown is drawn against the server's clock rather than the browser's.
     */
    public record AttemptView(
            UUID attemptId,
            String candidateName,
            String status,
            UUID examId,
            UUID examVersionId,
            String contentHash,
            String sectionType,
            OffsetDateTime serverNowUtc,
            OffsetDateTime startedAtUtc,
            OffsetDateTime targetEndAtUtc,
            PublishedExamSnapshot snapshot,
            Map<String, JsonNode> answers,
            Map<String, Boolean> reviewFlags,
            long lastAcceptedSequence) {
    }

    public record CreateTestSessionCommand(
            UUID examId,
            UUID examVersionId,
            String candidateName,
            List<String> sections) {
    }

    public record TestSessionView(
            UUID sessionId,
            UUID examId,
            UUID examVersionId,
            String candidateName,
            List<String> sections,
            int currentIndex,
            String currentSection,
            String status,
            List<UUID> attemptIds,
            UUID currentAttemptId) {
    }
}
