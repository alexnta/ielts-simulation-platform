package com.ielts.catalog.infrastructure;

import com.ielts.catalog.domain.CatalogOrdering;
import com.ielts.catalog.domain.CatalogPublication;
import com.ielts.catalog.domain.Exam;
import com.ielts.catalog.domain.ExamVersion;
import com.ielts.catalog.domain.ExamVersionStatus;
import com.ielts.catalog.domain.ExamVisibility;
import com.ielts.catalog.domain.PublicRequestState;
import com.ielts.catalog.domain.Part;
import com.ielts.catalog.domain.Question;
import com.ielts.catalog.domain.QuestionGroup;
import com.ielts.catalog.domain.QuestionType;
import com.ielts.catalog.domain.Section;
import com.ielts.catalog.infrastructure.CatalogAdminViews.AdminAnswerKeyUpdate;
import com.ielts.catalog.infrastructure.CatalogAdminViews.AdminAnswerKeyUpdateResult;
import com.ielts.catalog.infrastructure.CatalogAdminViews.AdminDeleteResult;
import com.ielts.catalog.infrastructure.CatalogAdminViews.AdminExamSummary;
import com.ielts.catalog.infrastructure.CatalogAdminViews.AdminGroupDetails;
import com.ielts.catalog.infrastructure.CatalogAdminViews.AdminPartDetails;
import com.ielts.catalog.infrastructure.CatalogAdminViews.AdminPublishResult;
import com.ielts.catalog.infrastructure.CatalogAdminViews.AdminRenameResult;
import com.ielts.catalog.infrastructure.CatalogAdminViews.AdminQuestionDetails;
import com.ielts.catalog.infrastructure.CatalogAdminViews.AdminSectionDetails;
import com.ielts.catalog.infrastructure.CatalogAdminViews.AdminVersionDetails;
import com.ielts.catalog.infrastructure.CatalogAdminViews.PublicRequestSummary;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

@Service
public class CatalogAdminService {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ExamVersionRepository examVersions;
    private final ExamRepository exams;

    public CatalogAdminService(ExamVersionRepository examVersions, ExamRepository exams) {
        this.examVersions = examVersions;
        this.exams = exams;
    }

    @Transactional(readOnly = true)
    public List<AdminExamSummary> getAllExams() {
        return getAllExams(true);
    }

    @Transactional(readOnly = true)
    public List<AdminExamSummary> getAllExams(boolean includeClassPrivate) {
        return examVersions.findAll().stream()
                .filter(version -> includeClassPrivate || version.getExam().isPublic())
                .sorted(Comparator.comparing((ExamVersion version) -> version.getExam().getCode())
                        .thenComparingInt(ExamVersion::getVersionNumber))
                .map(version -> {
                    List<Question> questions = allQuestions(version);
                    return new AdminExamSummary(
                            version.getExam().getId(),
                            version.getExam().getCode(),
                            version.getExam().getName(),
                            version.getId(),
                            version.getVersionNumber(),
                            version.getStatus().displayName(),
                            version.getExam().getVisibility().displayName(),
                            version.getExam().getOwningClassId(),
                            version.getExam().getPublicRequestState().displayName(),
                            version.getContentHash(),
                            version.getPublishedAt(),
                            questions.size(),
                            (int) questions.stream().filter(CatalogAdminService::isAnswerKeyMissing).count());
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<AdminVersionDetails> getVersion(UUID examId, UUID versionId) {
        return getVersion(examId, versionId, true);
    }

    @Transactional(readOnly = true)
    public Optional<AdminVersionDetails> getVersion(UUID examId, UUID versionId, boolean includeClassPrivate) {
        return examVersions.findByIdAndExamId(versionId, examId)
                .filter(version -> includeClassPrivate || version.getExam().isPublic())
                .map(CatalogAdminService::projectVersion);
    }

    /** The source a draft was built from, when it was kept. */
    @Transactional(readOnly = true)
    public Optional<String> getDraftSource(UUID examId, UUID versionId, boolean includeClassPrivate) {
        return examVersions.findByIdAndExamId(versionId, examId)
                .filter(version -> includeClassPrivate || version.getExam().isPublic())
                .filter(version -> version.getStatus() == ExamVersionStatus.DRAFT)
                .map(ExamVersion::getSourceJson);
    }

    @Transactional
    public AdminAnswerKeyUpdateResult updateAnswerKeys(
            UUID examId,
            UUID versionId,
            List<AdminAnswerKeyUpdate> updates) {
        return updateAnswerKeys(examId, versionId, updates, true);
    }

    @Transactional
    public AdminAnswerKeyUpdateResult updateAnswerKeys(
            UUID examId,
            UUID versionId,
            List<AdminAnswerKeyUpdate> updates,
            boolean includeClassPrivate) {
        Optional<ExamVersion> found = examVersions.findByIdAndExamId(versionId, examId)
                .filter(version -> includeClassPrivate || version.getExam().isPublic());
        if (found.isEmpty()) {
            return new AdminAnswerKeyUpdateResult("NotFound", List.of("Exam version not found."), List.of());
        }

        ExamVersion version = found.get();
        if (version.getStatus() != ExamVersionStatus.DRAFT) {
            return new AdminAnswerKeyUpdateResult(
                    "Immutable", List.of("A published exam version cannot be modified."), List.of());
        }

        List<Question> questions = allQuestions(version);
        List<String> errors = new ArrayList<>();
        List<Question> targets = new ArrayList<>();
        List<List<String>> normalizedAnswers = new ArrayList<>();
        for (AdminAnswerKeyUpdate update : updates) {
            Optional<Question> target = questions.stream()
                    .filter(question -> question.getId().equals(update.questionId()))
                    .findFirst();
            if (target.isEmpty()) {
                errors.add("Question " + update.questionId() + " does not belong to this exam version.");
                continue;
            }

            Question question = target.get();
            List<String> acceptedAnswers = normalizeAnswers(update.acceptedAnswers());
            if (acceptedAnswers.isEmpty() && question.getType() != QuestionType.ESSAY) {
                errors.add("Question " + question.getNumber() + " requires at least one accepted answer.");
                continue;
            }

            targets.add(question);
            normalizedAnswers.add(acceptedAnswers);
        }

        // All or nothing: one bad row leaves the whole key set untouched, so a
        // half-applied correction can never be published.
        if (!errors.isEmpty()) {
            return new AdminAnswerKeyUpdateResult("Rejected", errors, List.of());
        }

        for (int index = 0; index < targets.size(); index++) {
            Question question = targets.get(index);
            question.updateAnswerKey(answerKeyJson(normalizedAnswers.get(index), question.getType()));
        }

        examVersions.save(version);
        return new AdminAnswerKeyUpdateResult("Updated", List.of(), List.of());
    }

    /**
     * Renames an exam and, if asked, moves its code.
     *
     * <p>There was no way to do this at all, which sounds like a small gap and
     * is not: the candidate library is ordered by code, so a paper named badly
     * once was ordered badly for ever, and the four-question seeded demo sat
     * above every real paper on every tab because "A" comes before "C".
     *
     * <p>Versions are not touched. What was published stays published, byte for
     * byte, with the same content hash - the attempts referencing it are
     * referencing the version, not the label on the exam.
     */
    @Transactional
    public AdminRenameResult rename(UUID examId, String code, String name) {
        Optional<Exam> found = exams.findById(examId);
        if (found.isEmpty()) {
            return new AdminRenameResult("NotFound", null, null, "No exam with that id.");
        }

        String normalizedCode;
        String trimmedName;
        try {
            normalizedCode = Exam.requireCode(code);
            trimmedName = Exam.requireName(name);
        } catch (IllegalArgumentException invalid) {
            return new AdminRenameResult("Invalid", null, null, invalid.getMessage());
        }

        Exam exam = found.get();
        // Codes are unique because a re-import finds an exam by its code; two
        // exams sharing one would make which version a file updates a coin toss.
        Optional<Exam> clash = exams.findByCode(normalizedCode);
        if (clash.isPresent() && !clash.get().getId().equals(examId)) {
            return new AdminRenameResult("Duplicate", null, null,
                    "Another exam already uses the code '" + normalizedCode + "'.");
        }

        exam.rename(normalizedCode, trimmedName);
        exams.save(exam);
        return new AdminRenameResult("Renamed", exam.getCode(), exam.getName(), null);
    }

    @Transactional
    public AdminPublishResult publish(UUID examId, UUID versionId) {
        return publish(examId, versionId, true);
    }

    @Transactional
    public AdminPublishResult publish(UUID examId, UUID versionId, boolean includeClassPrivate) {
        Optional<ExamVersion> found = examVersions.findByIdAndExamId(versionId, examId)
                .filter(version -> includeClassPrivate || version.getExam().isPublic());
        if (found.isEmpty()) {
            return new AdminPublishResult("NotFound", null, List.of("Exam version not found."));
        }

        ExamVersion version = found.get();
        if (version.getStatus() == ExamVersionStatus.PUBLISHED) {
            return new AdminPublishResult("Duplicate", version.getContentHash(), List.of());
        }

        List<String> validationErrors = CatalogPublication.validate(version);
        if (!validationErrors.isEmpty()) {
            return new AdminPublishResult("Invalid", null, validationErrors);
        }

        CatalogPublication.publish(version, OffsetDateTime.now(ZoneOffset.UTC));
        examVersions.save(version);
        return new AdminPublishResult("Published", version.getContentHash(), List.of());
    }

    @Transactional(readOnly = true)
    public List<PublicRequestSummary> publicRequests() {
        return exams.findByPublicRequestStateOrderByCode(PublicRequestState.PENDING).stream()
                .filter(exam -> exam.getVisibility() == ExamVisibility.CLASS)
                .map(exam -> new PublicRequestSummary(
                        exam.getId(),
                        exam.getCode(),
                        exam.getName(),
                        exam.getOwningClassId(),
                        exam.getPublicRequestState().displayName()))
                .toList();
    }

    @Transactional
    public AdminRenameResult approvePublicRequest(UUID examId) {
        Exam exam = exams.findByIdForUpdate(examId).orElse(null);
        if (exam == null || exam.getPublicRequestState() != PublicRequestState.PENDING) {
            return new AdminRenameResult("NotFound", null, null, "Public request not found.");
        }
        boolean hasPublished = exam.getVersions().stream()
                .anyMatch(version -> version.getStatus() == ExamVersionStatus.PUBLISHED);
        if (!hasPublished) {
            return new AdminRenameResult("Invalid", null, null, "A draft cannot become public until it is published.");
        }
        // Approval makes the paper public but keeps class provenance; class authors must copy
        // to a new private draft for later edits.
        exam.approvePublicRequest();
        exams.save(exam);
        return new AdminRenameResult("Approved", exam.getCode(), exam.getName(), null);
    }

    @Transactional
    public AdminRenameResult rejectPublicRequest(UUID examId) {
        Exam exam = exams.findByIdForUpdate(examId).orElse(null);
        if (exam == null || exam.getPublicRequestState() != PublicRequestState.PENDING) {
            return new AdminRenameResult("NotFound", null, null, "Public request not found.");
        }
        exam.rejectPublicRequest();
        exams.save(exam);
        return new AdminRenameResult("Rejected", exam.getCode(), exam.getName(), null);
    }

    /**
     * Deletes a draft version and its content. A published version is immutable
     * and can never be deleted; since an attempt can only be created from a
     * published version, no attempt can reference a draft.
     */
    @Transactional
    public AdminDeleteResult deleteDraft(UUID examId, UUID versionId) {
        Optional<ExamVersion> found = examVersions.findByIdAndExamId(versionId, examId);
        if (found.isEmpty()) {
            return new AdminDeleteResult("NotFound", List.of("Exam version not found."));
        }

        ExamVersion version = found.get();
        if (version.getStatus() != ExamVersionStatus.DRAFT) {
            return new AdminDeleteResult("Immutable", List.of("A published exam version cannot be deleted."));
        }

        examVersions.delete(version);
        if (examVersions.countByExamIdAndIdNot(examId, versionId) == 0) {
            exams.delete(version.getExam());
        }

        return new AdminDeleteResult("Deleted", List.of());
    }

    /** Trimmed, blanks dropped, and de-duplicated case-insensitively but keeping the first spelling. */
    private static List<String> normalizeAnswers(List<String> answers) {
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        List<String> result = new ArrayList<>();
        for (String answer : answers) {
            if (answer == null || answer.isBlank()) {
                continue;
            }
            String trimmed = answer.trim();
            if (seen.add(trimmed.toLowerCase(Locale.ROOT))) {
                result.add(trimmed);
            }
        }
        return result;
    }

    /**
     * Written in the shape the grader expects for the question's type. A
     * multiple-select answer is one combination that must be selected in full,
     * so it nests; writing it flat would leave the grader unable to match
     * anything and the question permanently wrong, with nothing to show for it.
     */
    private static String answerKeyJson(List<String> acceptedAnswers, QuestionType type) {
        ObjectNode root = MAPPER.createObjectNode();
        root.put("schemaVersion", CatalogPublication.CONTENT_SCHEMA_VERSION);
        ArrayNode answers = root.putArray("acceptedAnswers");
        if (type == QuestionType.MULTIPLE_SELECT) {
            ArrayNode combination = answers.addArray();
            acceptedAnswers.forEach(combination::add);
        } else {
            acceptedAnswers.forEach(answers::add);
        }
        return root.toString();
    }

    private static List<Question> allQuestions(ExamVersion version) {
        return version.getSections().stream()
                .flatMap(section -> section.getParts().stream())
                .flatMap(part -> part.getQuestionGroups().stream())
                .flatMap(group -> group.getQuestions().stream())
                .toList();
    }

    private static AdminVersionDetails projectVersion(ExamVersion version) {
        return new AdminVersionDetails(
                version.getExam().getId(),
                version.getExam().getCode(),
                version.getExam().getName(),
                version.getId(),
                version.getVersionNumber(),
                version.getStatus().displayName(),
                version.getExam().getVisibility().displayName(),
                version.getExam().getOwningClassId(),
                version.getExam().getPublicRequestState().displayName(),
                version.getSections().stream()
                        .sorted(Comparator.comparingInt(Section::getDisplayOrder))
                        .map(section -> new AdminSectionDetails(
                                section.getId(),
                                section.getType().displayName(),
                                section.getDurationSeconds(),
                                section.getParts().stream()
                                        .sorted(Comparator.comparingInt(Part::getDisplayOrder))
                                        .map(CatalogAdminService::projectPart)
                                        .toList()))
                        .toList());
    }

    private static AdminPartDetails projectPart(Part part) {
        return new AdminPartDetails(
                part.getId(),
                part.getNumber(),
                part.getTitle(),
                part.getQuestionGroups().stream()
                        .sorted(CatalogOrdering.BY_FIRST_QUESTION)
                        .map(CatalogAdminService::projectGroup)
                        .toList());
    }

    private static AdminGroupDetails projectGroup(QuestionGroup group) {
        return new AdminGroupDetails(
                group.getId(),
                group.getTitle(),
                group.getInstructions(),
                group.getContentJson(),
                group.getQuestions().stream()
                        .sorted(Comparator.comparingInt(Question::getDisplayOrder))
                        .map(CatalogAdminService::projectQuestion)
                        .toList());
    }

    private static AdminQuestionDetails projectQuestion(Question question) {
        List<String> acceptedAnswers = acceptedAnswers(question);
        return new AdminQuestionDetails(
                question.getId(),
                question.getNumber(),
                question.getType().displayName(),
                question.getDefinitionJson(),
                acceptedAnswers,
                acceptedAnswers.isEmpty() && question.getType() != QuestionType.ESSAY);
    }

    private static boolean isAnswerKeyMissing(Question question) {
        return acceptedAnswers(question).isEmpty() && question.getType() != QuestionType.ESSAY;
    }

    /**
     * The answers an editor sees and edits.
     *
     * <p>A multiple-select key holds combinations rather than single answers —
     * {@code [["B","E"]]} — so its letters are read out of the first
     * combination. Reading only the string entries, as this once did, made every
     * multiple-select question report a missing answer key when it had one, and
     * invited an editor to "fix" a key that was never broken.
     */
    private static List<String> acceptedAnswers(Question question) {
        try {
            JsonNode answers = MAPPER.readTree(question.getAnswerKeyJson()).get("acceptedAnswers");
            if (answers == null || !answers.isArray()) {
                return List.of();
            }

            List<String> result = new ArrayList<>();
            for (JsonNode answer : answers) {
                if (answer.isString() && !answer.stringValue().isBlank()) {
                    result.add(answer.stringValue());
                } else if (answer.isArray()) {
                    for (JsonNode letter : answer) {
                        if (letter.isString() && !letter.stringValue().isBlank()) {
                            result.add(letter.stringValue());
                        }
                    }
                    // One combination is what an editor works with; a key carrying
                    // several is left to the importer that wrote it.
                    break;
                }
            }
            return result;
        } catch (JacksonException exception) {
            return List.of();
        }
    }
}
