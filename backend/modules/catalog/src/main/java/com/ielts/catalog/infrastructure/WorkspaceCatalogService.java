package com.ielts.catalog.infrastructure;

import com.ielts.catalog.domain.CatalogOrdering;
import com.ielts.catalog.domain.CatalogPublication;
import com.ielts.catalog.domain.Exam;
import com.ielts.catalog.domain.ExamVersion;
import com.ielts.catalog.domain.ExamVersionStatus;
import com.ielts.catalog.domain.Part;
import com.ielts.catalog.domain.Question;
import com.ielts.catalog.domain.QuestionGroup;
import com.ielts.catalog.domain.Section;
import com.ielts.catalog.infrastructure.CatalogAdminViews.AdminPublishResult;
import com.ielts.catalog.infrastructure.CatalogImportService.CatalogImportResult;
import com.ielts.catalog.infrastructure.CatalogViews.ExamSectionSummary;
import com.ielts.catalog.infrastructure.CatalogViews.ExamSummary;
import com.ielts.contracts.ClassActor;
import com.ielts.contracts.ClassroomAccess;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Catalog part of the class workspace. Classroom supplies every actor predicate. */
@Service
public class WorkspaceCatalogService {

    public record SourceResponse(String sourceJson, String revision) {
    }

    public record SaveSourceResult(CatalogImportResult importResult, String revision) {
    }

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ExamRepository exams;
    private final ExamVersionRepository examVersions;
    private final CatalogImportService importer;
    private final ObjectProvider<ClassroomAccess> classrooms;

    public WorkspaceCatalogService(
            ExamRepository exams,
            ExamVersionRepository examVersions,
            CatalogImportService importer,
            ObjectProvider<ClassroomAccess> classrooms) {
        this.exams = exams;
        this.examVersions = examVersions;
        this.importer = importer;
        this.classrooms = classrooms;
    }

    @Transactional(readOnly = true)
    public Optional<List<ExamSummary>> papers(UUID classId, ClassActor actor) {
        ClassroomAccess access = classrooms.getIfAvailable();
        if (access == null || !access.canView(classId, actor)) {
            return Optional.empty();
        }
        boolean canTeach = access.canTeach(classId, actor);
        return Optional.of(exams.findByOwningClassIdOrderByCode(classId).stream()
                .flatMap(exam -> exam.getVersions().stream())
                .filter(version -> canTeach || version.getStatus() == ExamVersionStatus.PUBLISHED)
                .map(WorkspaceCatalogService::toSummary)
                .sorted(Comparator.comparing(ExamSummary::code).thenComparingInt(ExamSummary::versionNumber))
                .toList());
    }

    @Transactional
    public Optional<CatalogImportResult> importSource(UUID classId, ClassActor actor, String name, String sourceJson) {
        ClassroomAccess access = classrooms.getIfAvailable();
        if (access == null || !access.canTeach(classId, actor)) {
            return Optional.empty();
        }
        return Optional.of(importer.importSourceForClass(classId, name, sourceJson));
    }

    @Transactional(readOnly = true)
    public Optional<SourceResponse> source(UUID classId, ClassActor actor, UUID examId, UUID versionId) {
        ClassroomAccess access = classrooms.getIfAvailable();
        if (access == null || !access.canTeach(classId, actor)) {
            return Optional.empty();
        }
        ExamVersion version = classOnlyVersion(classId, examId, versionId).orElse(null);
        if (version == null || version.getStatus() != ExamVersionStatus.DRAFT || version.getSourceJson() == null) {
            return Optional.empty();
        }
        return Optional.of(new SourceResponse(version.getSourceJson(), revisionOf(version.getSourceJson())));
    }

    @Transactional
    public Optional<SaveSourceResult> replaceSource(
            UUID classId,
            ClassActor actor,
            UUID examId,
            UUID versionId,
            String sourceJson,
            String expectedRevision) {
        ClassroomAccess access = classrooms.getIfAvailable();
        if (access == null || !access.canTeach(classId, actor)) {
            return Optional.empty();
        }
        if (expectedRevision == null || expectedRevision.isBlank()) {
            return Optional.of(new SaveSourceResult(
                    new CatalogImportResult("MissingRevision", examId, versionId, null, null, 0, 0), null));
        }
        ExamVersion locked = examVersions.findByIdAndExamIdForUpdate(versionId, examId)
                .filter(version -> version.getExam().belongsToClass(classId))
                .filter(version -> version.getExam().isClassOnly())
                .orElse(null);
        if (locked == null) {
            return Optional.of(new SaveSourceResult(
                    new CatalogImportResult("NotFound", examId, versionId, null, null, 0, 0), null));
        }
        if (locked.getStatus() != ExamVersionStatus.DRAFT) {
            return Optional.of(new SaveSourceResult(new CatalogImportResult(
                    "Immutable", examId, versionId, locked.getExam().getCode(), locked.getExam().getName(),
                    0, locked.getVersionNumber()), null));
        }
        String current = locked.getSourceJson();
        if (current == null || !revisionOf(current).equals(expectedRevision)) {
            return Optional.of(new SaveSourceResult(new CatalogImportResult(
                    "StaleRevision", examId, versionId, locked.getExam().getCode(), locked.getExam().getName(),
                    0, locked.getVersionNumber()), current == null ? null : revisionOf(current)));
        }
        CatalogImportResult replaced = importer.replaceClassDraft(classId, examId, versionId, sourceJson);
        ExamVersion saved = examVersions.findByIdAndExamId(versionId, examId).orElse(null);
        return Optional.of(new SaveSourceResult(replaced, saved == null ? null : revisionOf(saved.getSourceJson())));
    }

    @Transactional
    public Optional<AdminPublishResult> publishPrivate(UUID classId, ClassActor actor, UUID examId, UUID versionId) {
        ClassroomAccess access = classrooms.getIfAvailable();
        if (access == null || !access.canTeach(classId, actor)) {
            return Optional.empty();
        }
        ExamVersion version = classOnlyVersionForUpdate(classId, examId, versionId).orElse(null);
        if (version == null) {
            return Optional.of(new AdminPublishResult("NotFound", null, List.of("Exam version not found.")));
        }
        if (version.getStatus() == ExamVersionStatus.PUBLISHED) {
            return Optional.of(new AdminPublishResult("Duplicate", version.getContentHash(), List.of()));
        }
        List<String> validationErrors = CatalogPublication.validate(version);
        if (!validationErrors.isEmpty()) {
            return Optional.of(new AdminPublishResult("Invalid", null, validationErrors));
        }
        CatalogPublication.publish(version, OffsetDateTime.now(ZoneOffset.UTC));
        examVersions.save(version);
        return Optional.of(new AdminPublishResult("Published", version.getContentHash(), List.of()));
    }

    @Transactional
    public Optional<String> requestPublic(UUID classId, ClassActor actor, UUID examId, UUID versionId) {
        ClassroomAccess access = classrooms.getIfAvailable();
        if (access == null || !access.canTeach(classId, actor)) {
            return Optional.empty();
        }
        Exam exam = exams.findByIdForUpdate(examId)
                .filter(candidate -> candidate.belongsToClass(classId))
                .filter(Exam::isClassOnly)
                .orElse(null);
        if (exam == null) {
            return Optional.of("NotFound");
        }
        ExamVersion version = exam.getVersions().stream()
                .filter(candidate -> candidate.getId().equals(versionId))
                .findFirst()
                .orElse(null);
        if (version == null) {
            return Optional.of("NotFound");
        }
        if (version.getStatus() != ExamVersionStatus.PUBLISHED) {
            return Optional.of("Draft");
        }
        exam.requestPublic();
        exams.save(exam);
        return Optional.of("Pending");
    }

    @Transactional
    public Optional<CatalogImportResult> copyPublic(UUID classId, ClassActor actor, UUID examId, UUID versionId) {
        ClassroomAccess access = classrooms.getIfAvailable();
        if (access == null || !access.canTeach(classId, actor)) {
            return Optional.empty();
        }
        return Optional.of(importer.copyPublishedPublicToClass(classId, examId, versionId));
    }

    private Optional<ExamVersion> classOnlyVersion(UUID classId, UUID examId, UUID versionId) {
        return examVersions.findByIdAndExamId(versionId, examId)
                .filter(version -> version.getExam().belongsToClass(classId))
                .filter(version -> version.getExam().isClassOnly());
    }

    private Optional<ExamVersion> classOnlyVersionForUpdate(UUID classId, UUID examId, UUID versionId) {
        return examVersions.findByIdAndExamIdForUpdate(versionId, examId)
                .filter(version -> version.getExam().belongsToClass(classId))
                .filter(version -> version.getExam().isClassOnly());
    }

    private static String revisionOf(String sourceJson) {
        if (sourceJson == null) {
            return null;
        }
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(canonicalJson(sourceJson).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte item : hash) {
                hex.append(String.format("%02x", item));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable.", ex);
        }
    }

    private static String canonicalJson(String sourceJson) {
        try {
            StringBuilder builder = new StringBuilder(sourceJson.length());
            appendCanonical(MAPPER.readTree(sourceJson), builder);
            return builder.toString();
        } catch (JacksonException exception) {
            return sourceJson;
        }
    }

    private static void appendCanonical(JsonNode node, StringBuilder builder) {
        if (node == null || node.isNull()) {
            builder.append("null");
            return;
        }
        if (node.isObject()) {
            builder.append('{');
            List<? extends java.util.Map.Entry<String, JsonNode>> entries = node.propertyStream()
                    .sorted(java.util.Map.Entry.comparingByKey())
                    .toList();
            for (int index = 0; index < entries.size(); index++) {
                if (index > 0) {
                    builder.append(',');
                }
                builder.append(quoteJson(entries.get(index).getKey())).append(':');
                appendCanonical(entries.get(index).getValue(), builder);
            }
            builder.append('}');
            return;
        }
        if (node.isArray()) {
            builder.append('[');
            int index = 0;
            for (JsonNode item : node) {
                if (index++ > 0) {
                    builder.append(',');
                }
                appendCanonical(item, builder);
            }
            builder.append(']');
            return;
        }
        builder.append(node);
    }

    private static String quoteJson(String value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (JacksonException exception) {
            throw new IllegalStateException("JSON string quoting failed.", exception);
        }
    }

    private static ExamSummary toSummary(ExamVersion version) {
        Exam exam = version.getExam();
        return new ExamSummary(
                exam.getId(),
                exam.getCode(),
                exam.getName(),
                version.getId(),
                version.getVersionNumber(),
                exam.getVisibility().displayName(),
                exam.getOwningClassId(),
                exam.getPublicRequestState().displayName(),
                version.getPublishedAt(),
                version.getSections().stream()
                        .sorted(Comparator.comparingInt(Section::getDisplayOrder))
                        .map(section -> new ExamSectionSummary(
                                section.getType().displayName(),
                                section.getDurationSeconds(),
                                section.getParts().size(),
                                countQuestions(section)))
                        .toList());
    }

    private static int countQuestions(Section section) {
        return section.getParts().stream()
                .flatMap(part -> part.getQuestionGroups().stream())
                .mapToInt(group -> group.getQuestions().size())
                .sum();
    }
}
