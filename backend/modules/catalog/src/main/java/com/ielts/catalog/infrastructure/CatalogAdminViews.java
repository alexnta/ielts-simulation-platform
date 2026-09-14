package com.ielts.catalog.infrastructure;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * The admin console's projections. Unlike the candidate views, these do carry
 * accepted answers — which is why the endpoint serving them refuses to do so for
 * a published version.
 */
public final class CatalogAdminViews {

    private CatalogAdminViews() {
    }

    public record AdminExamSummary(
            UUID examId,
            String code,
            String name,
            UUID examVersionId,
            int versionNumber,
            String status,
            String visibility,
            UUID owningClassId,
            String publicRequestState,
            String contentHash,
            OffsetDateTime publishedAt,
            int questionCount,
            int missingAnswerKeyCount) {
    }

    public record AdminVersionDetails(
            UUID examId,
            String code,
            String name,
            UUID examVersionId,
            int versionNumber,
            String status,
            String visibility,
            UUID owningClassId,
            String publicRequestState,
            List<AdminSectionDetails> sections) {
    }

    public record AdminSectionDetails(
            UUID id,
            String type,
            int durationSeconds,
            List<AdminPartDetails> parts) {
    }

    public record AdminPartDetails(
            UUID id,
            int number,
            String title,
            List<AdminGroupDetails> questionGroups) {
    }

    public record AdminGroupDetails(
            UUID id,
            String title,
            String instructions,
            String contentJson,
            List<AdminQuestionDetails> questions) {
    }

    public record AdminQuestionDetails(
            UUID id,
            int number,
            String type,
            String definitionJson,
            List<String> acceptedAnswers,
            boolean missingAnswerKey) {
    }

    public record AdminAnswerKeyUpdate(UUID questionId, List<String> acceptedAnswers) {
    }

    public record AdminAnswerKeyUpdateResult(String outcome, List<String> errors, List<String> validationErrors) {
    }

    public record AdminPublishResult(String outcome, String contentHash, List<String> errors) {
    }

    /** {@code outcome} is Renamed, NotFound, Duplicate or Invalid. */
    public record AdminRenameResult(String outcome, String code, String name, String error) {
    }

    public record AdminDeleteResult(String outcome, List<String> errors) {
    }

    public record PublicRequestSummary(
            UUID examId,
            String code,
            String name,
            UUID owningClassId,
            String publicRequestState) {
    }
}
