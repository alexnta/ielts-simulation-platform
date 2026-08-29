package com.ielts.catalog.infrastructure;

import com.ielts.catalog.domain.Exam;
import com.ielts.catalog.domain.ExamVersion;
import java.util.Comparator;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Imports a source file as an unpublished draft. Shared by the seed importer and
 * the admin endpoint, so both land content the same way.
 */
@Service
public class CatalogImportService {

    public record CatalogImportResult(
            String outcome,
            UUID examId,
            UUID examVersionId,
            String code,
            String name,
            int questionCount) {
    }

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ExamRepository exams;

    public CatalogImportService(ExamRepository exams) {
        this.exams = exams;
    }

    @Transactional
    public CatalogImportResult importSource(String requestedCode, String requestedName, String sourceJson) {
        if (sourceJson == null || sourceJson.isEmpty()) {
            throw new IllegalArgumentException("sourceJson must not be null or empty");
        }

        JsonNode root;
        try {
            root = MAPPER.readTree(sourceJson);
        } catch (JacksonException exception) {
            throw new IllegalStateException("Source is not valid JSON: " + exception.getOriginalMessage(), exception);
        }

        JsonNode id = root.get("id");
        if (id == null || !id.isString()) {
            throw new IllegalStateException("Source property 'id' is required.");
        }
        String sourceId = id.stringValue();
        JsonNode title = root.get("title");
        String sourceTitle = title != null && title.isString() ? title.stringValue() : sourceId;

        String code = requestedCode == null || requestedCode.isBlank() ? sourceId : requestedCode.trim();
        String name = requestedName == null || requestedName.isBlank() ? sourceTitle : requestedName.trim();

        // Importing the same code twice reports the existing exam rather than
        // stacking a second copy of the same material.
        Optional<Exam> existing = exams.findByCode(code);
        if (existing.isPresent()) {
            ExamVersion latest = existing.get().getVersions().stream()
                    .max(Comparator.comparingInt(ExamVersion::getVersionNumber))
                    .orElseThrow();
            return new CatalogImportResult(
                    "Duplicate",
                    existing.get().getId(),
                    latest.getId(),
                    existing.get().getCode(),
                    existing.get().getName(),
                    countQuestions(latest));
        }

        Exam exam = CatalogDraftImport.buildDraft(
                new CatalogDraftImport.DraftSource("", code, name), sourceJson);

        // Ids are derived from the source id, so a new code whose content id
        // already exists would otherwise silently overwrite another exam.
        if (exams.existsById(exam.getId())) {
            throw new IllegalStateException("Exam code '" + code
                    + "' is new but its deterministic identity collides with an existing exam."
                    + " Choose a different code.");
        }

        exams.save(exam);
        ExamVersion version = exam.getVersions().get(0);
        return new CatalogImportResult(
                "Imported", exam.getId(), version.getId(), exam.getCode(), exam.getName(), countQuestions(version));
    }

    private static int countQuestions(ExamVersion version) {
        return version.getSections().stream()
                .flatMap(section -> section.getParts().stream())
                .flatMap(part -> part.getQuestionGroups().stream())
                .mapToInt(group -> group.getQuestions().size())
                .sum();
    }
}
