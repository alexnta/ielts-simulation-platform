package com.ielts.api.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.ielts.catalog.domain.DeterministicId;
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
