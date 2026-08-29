package com.ielts.contracts;

import java.util.List;
import java.util.UUID;

/**
 * The exam content an attempt is created from, as the candidate may see it.
 * Answer keys are absent by construction, not by filtering.
 */
public final class CatalogExamSnapshot {

    private CatalogExamSnapshot() {
    }

    public record PublishedExamSnapshot(
            int schemaVersion,
            UUID examId,
            String examCode,
            String examName,
            UUID examVersionId,
            int versionNumber,
            String contentHash,
            List<ExamSectionSnapshot> sections) {
    }

    public record ExamSectionSnapshot(
            UUID id,
            String type,
            int durationSeconds,
            int displayOrder,
            List<ExamPartSnapshot> parts) {
    }

    public record ExamPartSnapshot(
            UUID id,
            int number,
            String title,
            int displayOrder,
            List<ExamQuestionGroupSnapshot> questionGroups) {
    }

    public record ExamQuestionGroupSnapshot(
            UUID id,
            String title,
            String instructions,
            String contentJson,
            List<ExamQuestionSnapshot> questions) {
    }

    public record ExamQuestionSnapshot(
            UUID id,
            int number,
            String type,
            String definitionJson,
            int displayOrder) {
    }
}
