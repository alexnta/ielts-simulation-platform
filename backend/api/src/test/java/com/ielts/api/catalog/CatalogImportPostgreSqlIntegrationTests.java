package com.ielts.api.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ielts.catalog.domain.CatalogContentHash;
import com.ielts.catalog.domain.DeterministicId;
import com.ielts.catalog.infrastructure.CatalogAdminService;
import com.ielts.catalog.infrastructure.CatalogAdminViews.AdminRenameResult;
import com.ielts.catalog.infrastructure.CatalogImportService;
import com.ielts.catalog.infrastructure.CatalogImportService.CatalogImportResult;
import com.ielts.catalog.infrastructure.ExamVersionRepository;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Importing is where content enters the platform, and the ids it derives are
 * shared by everything downstream, so these pin both what an import produces and
 * what it refuses to do.
 */
@SpringBootTest
@Testcontainers
@TestPropertySource(properties = "ielts.admin.jwt.secret-key=integration-test-admin-jwt-secret-key-32ch")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class CatalogImportPostgreSqlIntegrationTests {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired
    private CatalogImportService importer;

    @Autowired
    private CatalogAdminService catalogAdmin;

    @Autowired
    private ExamVersionRepository examVersions;

    /** Reading a lazy graph needs a session; these tests commit between steps. */
    @Autowired
    private TransactionTemplate inTransaction;

    /**
     * The same source under a fresh exam id: every inner id is prefixed so two
     * tests do not collide, except where a test wants exactly that.
     */
    private static String source(String examId) {
        return source(examId, examId);
    }

    /** Inner ids come from {@code idPrefix}, so two exams can be made to collide on purpose. */
    private static String source(String examId, String idPrefix) {
        try {
            ObjectNode root = (ObjectNode) MAPPER.readTree(new ClassPathResource("import-parity-source.json")
                    .getInputStream());
            prefixInnerIds(root, idPrefix);
            root.put("id", examId);
            return root.toString();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static void prefixInnerIds(JsonNode node, String prefix) {
        if (node instanceof ObjectNode object) {
            JsonNode id = object.get("id");
            if (id != null && id.isString()) {
                object.put("id", prefix + "-" + id.stringValue());
            }
            object.propertyStream().forEach(entry -> prefixInnerIds(entry.getValue(), prefix));
        } else if (node.isArray()) {
            node.forEach(item -> prefixInnerIds(item, prefix));
        }
    }

    /** The same exam with one answer key corrected, which is what a revision is for. */
    private static String correctedSource(String examId) {
        return source(examId).replace("1901", "1902");
    }

    @Test
    @Transactional
    @DisplayName("derives ids from the source, so the same source always lands the same exam")
    void derivesIdsFromTheSource() {
        CatalogImportResult result = importer.importSource(null, null, source("SRC-A"));

        assertThat(result.outcome()).isEqualTo("Imported");
        assertThat(result.code()).isEqualTo("SRC-A");
        assertThat(result.examId()).isEqualTo(DeterministicId.forName("exam:SRC-A"));
        assertThat(result.examVersionId()).isEqualTo(DeterministicId.forName("version:SRC-A"));
        assertThat(result.questionCount()).isEqualTo(16);
    }

    @Test
    @Transactional
    @DisplayName("an exam can be renamed and moved to another code, and its version does not move with it")
    void anExamCanBeRenamed() {
        CatalogImportResult imported = importer.importSource(null, null, source("RENAME-ME", "rename"));
        String hashBefore = examVersions.findById(imported.examVersionId()).orElseThrow().getContentHash();

        AdminRenameResult renamed = catalogAdmin.rename(imported.examId(), "zz-renamed", "Renamed Properly");

        assertThat(renamed.outcome()).isEqualTo("Renamed");
        // Upper-cased, because that is what every other comparison on a code does.
        assertThat(renamed.code()).isEqualTo("ZZ-RENAMED");
        assertThat(renamed.name()).isEqualTo("Renamed Properly");

        // The version is what attempts reference, and it did not move: same id,
        // same content hash. Renaming changes the label on the folder, not the
        // papers in it.
        assertThat(examVersions.findById(imported.examVersionId()).orElseThrow().getContentHash())
                .isEqualTo(hashBefore);
    }

    @Test
    @Transactional
    @DisplayName("a rename onto a code another exam already uses is refused")
    void renamingOntoATakenCodeIsRefused() {
        importer.importSource(null, null, source("TAKEN-CODE", "taken"));
        CatalogImportResult second = importer.importSource(null, null, source("FREE-CODE", "free"));

        AdminRenameResult refused = catalogAdmin.rename(second.examId(), "TAKEN-CODE", "Second");

        // Two exams under one code would make which of them a re-import updates
        // a coin toss.
        assertThat(refused.outcome()).isEqualTo("Duplicate");
    }

    @Test
    @Transactional
    @DisplayName("a rename to a blank code or name is refused rather than stored")
    void renamingToNothingIsRefused() {
        CatalogImportResult imported = importer.importSource(null, null, source("KEEP-NAME", "keep"));

        assertThat(catalogAdmin.rename(imported.examId(), "  ", "Fine").outcome()).isEqualTo("Invalid");
        assertThat(catalogAdmin.rename(imported.examId(), "FINE", " ").outcome()).isEqualTo("Invalid");
    }

    @Test
    @Transactional
    @DisplayName("re-importing the same code reports the existing exam instead of a second copy")
    void reimportingReportsTheExistingExam() {
        importer.importSource(null, null, source("SRC-B"));
        CatalogImportResult again = importer.importSource(null, null, source("SRC-B"));

        assertThat(again.outcome()).isEqualTo("Duplicate");
        assertThat(again.examId()).isEqualTo(DeterministicId.forName("exam:SRC-B"));
        assertThat(again.questionCount()).isEqualTo(16);
    }

    @Test
    @DisplayName("a source whose inner ids collide is refused, not merged over the exam that owns them")
    void refusesToOverwriteAnotherExamsRows() {
        String first = source("SRC-C");
        // A different exam code over the same inner ids: the derived part ids
        // collide with the exam already holding them.
        String colliding = source("SRC-D", "SRC-C");

        importer.importSource(null, null, first);

        // Assigned ids make this the case Spring Data would otherwise turn into a
        // merge, silently moving the first exam's parts under the second.
        try {
            importer.importSource(null, null, colliding);
            org.junit.jupiter.api.Assertions.fail("a colliding import should not succeed");
        } catch (DataIntegrityViolationException expected) {
            // The constraint is what refuses it, as on the .NET host.
        }

        inTransaction.executeWithoutResult(status -> {
            var stored = examVersions.findById(DeterministicId.forName("version:SRC-C")).orElseThrow();
            assertThat(stored.getSections()).hasSize(3);
            assertThat(stored.getSections().stream().mapToInt(section -> section.getParts().size()).sum())
                    .as("the first exam keeps every part it started with")
                    .isEqualTo(3);
        });
    }

    @Test
    @DisplayName("a corrected file for a published exam lands as a new draft version, leaving the published one alone")
    void reimportingPublishedContentCreatesARevision() {
        CatalogImportResult first = importer.importSource(null, null, source("SRC-F"));
        publish(first.examVersionId());

        // The same exam with one answer corrected: exactly the case that used to
        // be impossible, because a published version cannot be edited.
        CatalogImportResult revision = importer.importSource(null, null, correctedSource("SRC-F"));

        assertThat(revision.outcome()).isEqualTo("Revised");
        assertThat(revision.versionNumber()).isEqualTo(2);
        assertThat(revision.examId())
                .as("a revision belongs to the same exam, so candidates see one exam and not two")
                .isEqualTo(first.examId());
        assertThat(revision.examVersionId())
                .as("scoping the derived ids by version is what keeps the two versions from colliding")
                .isNotEqualTo(first.examVersionId());

        inTransaction.executeWithoutResult(status -> {
            var published = examVersions.findById(first.examVersionId()).orElseThrow();
            assertThat(published.getStatus().name()).isEqualTo("PUBLISHED");
            assertThat(answerKeys(published))
                    .as("the published version is untouched until the revision is published in its place")
                    .anyMatch(key -> key.contains("1901"));

            var draft = examVersions.findById(revision.examVersionId()).orElseThrow();
            assertThat(draft.getStatus().name()).isEqualTo("DRAFT");
            assertThat(answerKeys(draft)).anyMatch(key -> key.contains("1902"));
        });
    }

    @Test
    @DisplayName("re-uploading a published exam unchanged is a duplicate, not a pile of identical versions")
    void reimportingUnchangedPublishedContentIsADuplicate() {
        CatalogImportResult first = importer.importSource(null, null, source("SRC-G"));
        publish(first.examVersionId());

        CatalogImportResult again = importer.importSource(null, null, source("SRC-G"));

        assertThat(again.outcome()).isEqualTo("Duplicate");
        assertThat(again.versionNumber()).isEqualTo(1);
        assertThat(again.examVersionId()).isEqualTo(first.examVersionId());
    }

    /**
     * Publishes without going through validation: the parity fixture is deliberately
     * incomplete, and what these tests are about is what a re-import does to a version
     * that is already published.
     */
    @Test
    @Transactional
    @DisplayName("keeps the source a version was built from, so a draft can be edited later")
    void keepsTheSourceADraftWasBuiltFrom() {
        CatalogImportResult imported = importer.importSource(null, null, source("SRC-SOURCE"));

        String stored = examVersions.findById(imported.examVersionId()).orElseThrow().getSourceJson();

        assertThat(stored).isNotNull();
        assertThat(MAPPER.readTree(stored).get("id").stringValue()).isEqualTo("SRC-SOURCE");
    }

    @Test
    @Transactional
    @DisplayName("replaces a draft in place, keeping its id and version number")
    void replacesADraftInPlace() {
        CatalogImportResult imported = importer.importSource(null, null, source("SRC-EDIT"));
        int questionsBefore = imported.questionCount();

        CatalogImportResult replaced = importer.replaceDraft(
                imported.examId(), imported.examVersionId(), correctedSource("SRC-EDIT"));

        assertThat(replaced.outcome()).isEqualTo("Replaced");
        // The same version, not a second one beside it: a draft being edited must
        // not fork every time it is saved.
        assertThat(replaced.examVersionId()).isEqualTo(imported.examVersionId());
        assertThat(replaced.versionNumber()).isEqualTo(imported.versionNumber());
        assertThat(replaced.questionCount()).isEqualTo(questionsBefore);
        assertThat(examVersions.countByExamIdAndIdNot(imported.examId(), imported.examVersionId())).isZero();

        // And the new source is what comes back next time it is opened.
        String stored = examVersions.findById(imported.examVersionId()).orElseThrow().getSourceJson();
        assertThat(stored).contains("1902").doesNotContain("1901");
    }

    @Test
    @Transactional
    @DisplayName("refuses to edit a draft into a different exam identity")
    void refusesToEditADraftIntoADifferentIdentity() {
        CatalogImportResult imported = importer.importSource(null, null, source("SRC-IDENTITY"));

        // Changing the source id would derive a different version id, quietly
        // abandoning the draft rather than editing it.
        assertThatThrownBy(() -> importer.replaceDraft(
                imported.examId(), imported.examVersionId(), source("SRC-IDENTITY-RENAMED")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("source id has changed");
    }

    @Test
    @Transactional
    @DisplayName("refuses to edit a published version")
    void refusesToEditAPublishedVersion() {
        CatalogImportResult imported = importer.importSource(null, null, source("SRC-PUBLISHED-EDIT"));
        publish(imported.examVersionId());

        CatalogImportResult result = importer.replaceDraft(
                imported.examId(), imported.examVersionId(), correctedSource("SRC-PUBLISHED-EDIT"));

        assertThat(result.outcome()).isEqualTo("Immutable");
    }

    @Test
    @Transactional
    @DisplayName("publishes a Speaking section, whose prompts carry no answer key at all")
    void publishesSpeakingPromptsWithoutAnswerKeys() {
        CatalogImportResult imported = importer.importSource(null, null, speakingSource("SRC-SPEAKING"));

        assertThat(imported.outcome()).isEqualTo("Imported");
        // Four Part 1 questions, the Part 2 card, two Part 3 questions.
        assertThat(imported.questionCount()).isEqualTo(7);

        // Nothing is recorded and nothing is marked, so there is nothing for a
        // prompt to be marked against. Every other question type still must have
        // a key: publishing one without marks a right answer wrong.
        publish(imported.examVersionId());
        var version = examVersions.findById(imported.examVersionId()).orElseThrow();
        assertThat(version.getStatus().displayName()).isEqualTo("Published");

        var prompts = version.getSections().get(0).getParts().stream()
                .flatMap(part -> part.getQuestionGroups().stream())
                .flatMap(group -> group.getQuestions().stream())
                .toList();
        assertThat(prompts).allSatisfy(question -> {
            assertThat(question.getType().displayName()).isEqualTo("SpeakingPrompt");
            assertThat(question.getAnswerKeyJson()).doesNotContain("acceptedAnswers");
        });
    }

    @Test
    @Transactional
    @DisplayName("keeps the Part 2 card's timings, which are what the candidate rehearses against")
    void keepsTheCueCardTimings() {
        CatalogImportResult imported = importer.importSource(null, null, speakingSource("SRC-CUE"));

        String cueCard = examVersions.findById(imported.examVersionId()).orElseThrow()
                .getSections().get(0).getParts().stream()
                .filter(part -> part.getNumber() == 2)
                .flatMap(part -> part.getQuestionGroups().stream())
                .flatMap(group -> group.getQuestions().stream())
                .findFirst().orElseThrow()
                .getDefinitionJson();

        assertThat(cueCard).contains("\"preparationSeconds\":60").contains("\"talkSeconds\":120");
        assertThat(MAPPER.readTree(cueCard).get("cueCard").get("bullets").size()).isEqualTo(2);
    }

    /** One Speaking set: interview questions, a cue card, discussion questions. */
    private static String speakingSource(String examId) {
        return """
                {
                  "id": "%s", "title": "Speaking set", "test_type": "Academic",
                  "sections": [{"type": "Speaking", "duration_seconds": 900, "parts": [
                    {"id": "%s-p1", "part_number": 1, "title": "Part 1",
                     "prompts": ["Where do you live?", "Do you work or study?",
                                 "What do you do at weekends?", "Do you like cooking?"]},
                    {"id": "%s-p2", "part_number": 2, "title": "Part 2",
                     "cue_card": {"topic": "Describe a book you enjoyed.",
                                  "bullets": ["what it was about", "why you liked it"],
                                  "preparation_seconds": 60, "talk_seconds": 120}},
                    {"id": "%s-p3", "part_number": 3, "title": "Part 3",
                     "prompts": ["Do people read less than they used to?",
                                 "How do children learn to enjoy reading?"]}
                  ]}]
                }
                """.formatted(examId, examId, examId, examId);
    }

    private void publish(java.util.UUID versionId) {
        inTransaction.executeWithoutResult(status -> {
            var version = examVersions.findById(versionId).orElseThrow();
            version.setContentHash(CatalogContentHash.compute(version));
            version.publish(java.time.OffsetDateTime.now());
        });
    }

    private static List<String> answerKeys(com.ielts.catalog.domain.ExamVersion version) {
        return version.getSections().stream()
                .flatMap(section -> section.getParts().stream())
                .flatMap(part -> part.getQuestionGroups().stream())
                .flatMap(group -> group.getQuestions().stream())
                .map(question -> question.getAnswerKeyJson())
                .filter(key -> key != null)
                .toList();
    }

    @Test
    @Transactional
    @DisplayName("splits a table-completion row into one question per answered blank")
    void splitsTableCompletionRows() {
        importer.importSource(null, null, source("SRC-E"));

        var version = examVersions.findById(DeterministicId.forName("version:SRC-E")).orElseThrow();
        List<String> tableQuestions = version.getSections().stream()
                .flatMap(section -> section.getParts().stream())
                .flatMap(part -> part.getQuestionGroups().stream())
                .flatMap(group -> group.getQuestions().stream())
                .filter(question -> question.getType().displayName().equals("TableCompletion"))
                .map(question -> question.getAnswerKeyJson())
                .toList();

        // Two gaps carry an answer; the third carries none and becomes table text only.
        assertThat(tableQuestions).hasSize(2);
        assertThat(tableQuestions.toString()).contains("1901", "12m");
    }
}
