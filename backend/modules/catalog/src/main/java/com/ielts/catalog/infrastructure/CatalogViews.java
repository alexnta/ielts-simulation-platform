package com.ielts.catalog.infrastructure;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * The candidate-facing projections. None of them carries an answer key: what a
 * candidate can be shown is decided by the shape of these records, not by
 * remembering to strip a field on the way out.
 */
public final class CatalogViews {

    private CatalogViews() {
    }

    public record ExamSummary(
            UUID examId,
            String code,
            String name,
            UUID examVersionId,
            int versionNumber,
            String visibility,
            UUID owningClassId,
            String publicRequestState,
            OffsetDateTime publishedAt,
            List<ExamSectionSummary> sections) {
    }

    public record ExamSectionSummary(
            String type,
            int durationSeconds,
            int partCount,
            int questionCount) {
    }

    public record ExamVersionDetails(
            UUID examId,
            String code,
            String name,
            UUID examVersionId,
            int versionNumber,
            String visibility,
            UUID owningClassId,
            String publicRequestState,
            String contentHash,
            List<SectionDetails> sections) {
    }

    public record SectionDetails(
            UUID id,
            String type,
            int durationSeconds,
            List<PartDetails> parts) {
    }

    public record PartDetails(
            UUID id,
            int number,
            String title,
            List<QuestionGroupDetails> questionGroups) {
    }

    public record QuestionGroupDetails(
            UUID id,
            String title,
            String instructions,
            String contentJson,
            List<QuestionDetails> questions) {
    }

    public record QuestionDetails(
            UUID id,
            int number,
            String type,
            String definitionJson,
            int displayOrder) {
    }
}
