package com.ielts.attempt.domain;

import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

public final class AttemptMutations {

    private AttemptMutations() {
    }

    public record AnswerMutation(UUID questionId, JsonNode value) {
    }

    public record ReviewMutation(UUID questionId, boolean isFlagged) {
    }

    public enum MutationAcceptance {
        ACCEPTED("Accepted"),
        DUPLICATE("Duplicate"),
        STALE("Stale"),
        REJECTED("Rejected");

        private final String displayName;

        MutationAcceptance(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }
    }

    public enum SubmissionResult {
        SUBMITTED("Submitted"),
        DUPLICATE("Duplicate"),
        CONFLICT("Conflict"),
        REJECTED("Rejected");

        private final String displayName;

        SubmissionResult(String displayName) {
            this.displayName = displayName;
        }

        public String displayName() {
            return displayName;
        }
    }

    /**
     * The latest write-behind state for an attempt, grouped by client instance.
     * Produced from the Redis buffer and applied by the aggregate on a flush.
     */
    public record BufferedAttemptState(
            Map<String, Long> clientSequences,
            Map<String, Map<String, JsonNode>> clientAnswers,
            Map<String, Map<String, Boolean>> clientReviewFlags,
            java.time.OffsetDateTime bufferedAtUtc) {
    }
}
