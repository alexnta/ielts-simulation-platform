package com.ielts.catalog.infrastructure;

import com.ielts.catalog.domain.CatalogContentHash;
import com.ielts.catalog.domain.Exam;
import com.ielts.catalog.domain.ExamVisibility;
import com.ielts.catalog.domain.PublicRequestState;
import com.ielts.catalog.domain.ExamVersion;
import com.ielts.catalog.domain.ExamVersionStatus;
import java.util.Comparator;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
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
            int questionCount,
            int versionNumber) {
    }

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ExamRepository exams;
    private final ExamVersionRepository examVersions;

    public CatalogImportService(ExamRepository exams, ExamVersionRepository examVersions) {
        this.exams = exams;
        this.examVersions = examVersions;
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

        Optional<Exam> existing = exams.findByCode(code);
        if (existing.isPresent()) {
            Exam exam = existing.get();
            if (exam.getOwningClassId() != null) {
                throw new IllegalStateException("Exam code '" + code
                        + "' belongs to a class workspace and cannot be overwritten through the global importer.");
            }
            return importIntoExistingExam(exam, code, name, sourceJson);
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

        onlyVersion(exam).recordSource(sourceJson);
        exams.save(exam);
        return result("Imported", exam, onlyVersion(exam));
    }


    @Transactional
    public CatalogImportResult importSourceForClass(UUID classId, String requestedName, String sourceJson) {
        if (classId == null) {
            throw new IllegalArgumentException("classId is required.");
        }
        String namespace = "class:" + classId + ":" + UUID.randomUUID();
        String scopedSource = namespaceSource(sourceJson, namespace, false);
        String code = Exam.requireCode("CLS-" + classId.toString().substring(0, 8) + "-"
                + namespace.substring(namespace.length() - 8));
        String name = requestedName == null || requestedName.isBlank() ? sourceTitle(scopedSource) : requestedName.trim();
        Exam exam = CatalogDraftImport.buildDraft(
                new CatalogDraftImport.DraftSource("", code, name), scopedSource);
        Exam classExam = new Exam(
                exam.getId(),
                exam.getCode(),
                exam.getName(),
                exam.getType(),
                ExamVisibility.CLASS,
                classId,
                PublicRequestState.NOT_REQUESTED);
        classExam.getVersions().addAll(exam.getVersions());
        classExam.getVersions().forEach(version -> version.attachTo(classExam));
        onlyVersion(classExam).recordSource(scopedSource);
        exams.save(classExam);
        return result("Imported", classExam, onlyVersion(classExam));
    }

    @Transactional
    public CatalogImportResult copyPublishedPublicToClass(UUID classId, UUID examId, UUID versionId) {
        ExamVersion source = examVersions.findByIdAndExamIdAndStatus(versionId, examId, ExamVersionStatus.PUBLISHED)
                .filter(version -> version.getExam().isPublic())
                .orElse(null);
        if (source == null) {
            return new CatalogImportResult("NotFound", examId, versionId, null, null, 0, 0);
        }
        if (source.getSourceJson() == null || source.getSourceJson().isBlank()) {
            return new CatalogImportResult("SourceUnavailable", examId, versionId,
                    source.getExam().getCode(), source.getExam().getName(), 0, source.getVersionNumber());
        }
        String namespace = "class:" + classId + ":copy:" + UUID.randomUUID();
        String draftSource = namespaceSource(source.getSourceJson(), namespace, true);
        return importSourceForClass(classId, "Copy of " + source.getExam().getName(), draftSource);
    }

    @Transactional
    public CatalogImportResult replaceClassDraft(UUID classId, UUID examId, UUID versionId, String sourceJson) {
        Exam exam = exams.findById(examId).orElse(null);
        if (exam == null || !exam.belongsToClass(classId) || !exam.isClassOnly()) {
            return new CatalogImportResult("NotFound", examId, versionId, null, null, 0, 0);
        }
        ExamVersion version = exam.getVersions().stream()
                .filter(candidate -> candidate.getId().equals(versionId))
                .findFirst()
                .orElse(null);
        if (version == null || version.getSourceJson() == null || version.getSourceJson().isBlank()) {
            return new CatalogImportResult("NotFound", examId, versionId, exam.getCode(), exam.getName(), 0, 0);
        }
        String namespace = sourceNamespace(version.getSourceJson());
        return replaceDraft(examId, versionId, namespaceSource(sourceJson, namespace, false));
    }

    /**
     * Re-importing an exam that already exists. A published version is immutable,
     * so a correction — a mis-keyed answer, a question typed as multiple-choice
     * that should accept only the full combination — can only arrive as a new
     * version. Uploading the same material again is not a correction, so it is
     * reported as a duplicate instead of stacking versions that say the same thing.
     */
    private CatalogImportResult importIntoExistingExam(
            Exam exam, String code, String name, String sourceJson) {
        ExamVersion latest = exam.getVersions().stream()
                .max(Comparator.comparingInt(ExamVersion::getVersionNumber))
                .orElseThrow();

        // A draft is still editable in place, so send the caller there rather than
        // opening a second draft alongside it.
        if (latest.getStatus() != ExamVersionStatus.PUBLISHED) {
            return result("Duplicate", exam, latest);
        }

        // Rebuild the upload as if it were the published version: same version
        // number means the same derived ids, so the two content strings are
        // directly comparable and identical material compares equal.
        CatalogDraftImport.DraftSource source = new CatalogDraftImport.DraftSource("", code, name);
        ExamVersion asPublished = onlyVersion(
                CatalogDraftImport.buildDraft(source, sourceJson, latest.getVersionNumber(), null));
        if (CatalogContentHash.buildContent(asPublished).equals(CatalogContentHash.buildContent(latest))) {
            return result("Duplicate", exam, latest);
        }

        int versionNumber = latest.getVersionNumber() + 1;
        CatalogDraftImport.buildDraft(source, sourceJson, versionNumber, exam);
        ExamVersion revision = exam.getVersions().stream()
                .filter(candidate -> candidate.getVersionNumber() == versionNumber)
                .findFirst()
                .orElseThrow();
        revision.recordSource(sourceJson);
        exams.save(exam);
        return result("Revised", exam, revision);
    }

    /**
     * Replaces the content of a draft with a new source, in place.
     *
     * <p>The version keeps its id and its number, so the derived part, group and
     * question ids come out the same for any part of the source that did not
     * change. That is the whole point: a revision that arrives as a new version
     * would leave the draft the editor was working on beside it, and re-importing
     * under a new number moves every id.
     *
     * <p>Refused when the source id changes, because the version's own id is
     * derived from it: rebuilding would produce a different version entirely and
     * quietly abandon this one.
     */
    @Transactional
    public CatalogImportResult replaceDraft(UUID examId, UUID versionId, String sourceJson) {
        if (sourceJson == null || sourceJson.isBlank()) {
            throw new IllegalArgumentException("sourceJson must not be null or empty");
        }

        Exam exam = exams.findById(examId).orElse(null);
        if (exam == null) {
            return new CatalogImportResult("NotFound", examId, versionId, null, null, 0, 0);
        }

        ExamVersion existing = exam.getVersions().stream()
                .filter(version -> version.getId().equals(versionId))
                .findFirst()
                .orElse(null);
        if (existing == null) {
            return new CatalogImportResult("NotFound", examId, versionId, exam.getCode(), exam.getName(), 0, 0);
        }
        if (existing.getStatus() != ExamVersionStatus.DRAFT) {
            return new CatalogImportResult(
                    "Immutable", examId, versionId, exam.getCode(), exam.getName(), 0, existing.getVersionNumber());
        }

        int versionNumber = existing.getVersionNumber();
        CatalogDraftImport.DraftSource source =
                new CatalogDraftImport.DraftSource("", exam.getCode(), exam.getName());

        // Built against a throwaway exam first, so a source that fails validation
        // or moves the identity leaves the stored draft untouched.
        Exam rebuiltInto = CatalogDraftImport.buildDraft(source, sourceJson, versionNumber, null);
        ExamVersion rebuilt = rebuiltInto.getVersions().stream()
                .filter(version -> version.getVersionNumber() == versionNumber)
                .findFirst()
                .orElseThrow();
        if (!rebuilt.getId().equals(versionId)) {
            throw new IllegalStateException(
                    "The source id has changed, which would make this a different exam version."
                            + " Import it as a new exam instead of editing this draft.");
        }

        exam.getVersions().remove(existing);
        examVersions.delete(existing);
        examVersions.flush();

        CatalogDraftImport.buildDraft(source, sourceJson, versionNumber, exam);
        ExamVersion saved = exam.getVersions().stream()
                .filter(version -> version.getVersionNumber() == versionNumber)
                .findFirst()
                .orElseThrow();
        saved.recordSource(sourceJson);
        exams.save(exam);
        return result("Replaced", exam, saved);
    }

    private static String sourceTitle(String sourceJson) {
        JsonNode root = MAPPER.readTree(sourceJson);
        JsonNode title = root.get("title");
        return title != null && title.isString() && !title.stringValue().isBlank() ? title.stringValue() : "Class paper";
    }

    private static String namespaceSource(String sourceJson, String namespace, boolean stripAnswers) {
        if (sourceJson == null || sourceJson.isBlank()) {
            throw new IllegalArgumentException("sourceJson must not be null or empty");
        }
        JsonNode root = MAPPER.readTree(sourceJson);
        namespaceNode(root, namespace, stripAnswers, "root");
        return root.toString();
    }

    private static String sourceNamespace(String sourceJson) {
        JsonNode root = MAPPER.readTree(sourceJson);
        String id = root.get("id") != null && root.get("id").isString() ? root.get("id").stringValue() : "";
        int index = id.lastIndexOf(':');
        if (index <= 0) {
            throw new IllegalStateException("Stored class source is missing its server namespace.");
        }
        return id.substring(0, index);
    }

    private static void namespaceNode(JsonNode node, String namespace, boolean stripAnswers, String parentProperty) {
        if (node instanceof ObjectNode object) {
            JsonNode id = object.get("id");
            if (id != null && id.isString() && isPersistedSourceId(parentProperty)
                    && !id.stringValue().startsWith(namespace + ":")) {
                object.put("id", namespace + ":" + id.stringValue());
            }
            if (stripAnswers) {
                object.remove("answer");
                object.remove("accepted_answers");
                object.remove("is_correct");
            }
            object.propertyStream().forEach(entry ->
                    namespaceNode(entry.getValue(), namespace, stripAnswers, entry.getKey()));
        } else if (node instanceof ArrayNode array) {
            array.forEach(item -> namespaceNode(item, namespace, stripAnswers, parentProperty));
        }
    }

    private static boolean isPersistedSourceId(String parentProperty) {
        return switch (parentProperty) {
            case "root", "sections", "passages", "parts", "tasks", "question_groups", "questions",
                    "completion_gaps" -> true;
            default -> false;
        };
    }

    private static ExamVersion onlyVersion(Exam exam) {
        return exam.getVersions().get(0);
    }

    private static CatalogImportResult result(String outcome, Exam exam, ExamVersion version) {
        return new CatalogImportResult(
                outcome,
                exam.getId(),
                version.getId(),
                exam.getCode(),
                exam.getName(),
                countQuestions(version),
                version.getVersionNumber());
    }

    private static int countQuestions(ExamVersion version) {
        return version.getSections().stream()
                .flatMap(section -> section.getParts().stream())
                .flatMap(part -> part.getQuestionGroups().stream())
                .mapToInt(group -> group.getQuestions().size())
                .sum();
    }
}
