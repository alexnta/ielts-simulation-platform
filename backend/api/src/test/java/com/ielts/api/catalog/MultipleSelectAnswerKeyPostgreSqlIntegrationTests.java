package com.ielts.api.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.ielts.catalog.domain.DeterministicId;
import com.ielts.catalog.infrastructure.CatalogAdminService;
import com.ielts.catalog.infrastructure.CatalogAdminViews.AdminAnswerKeyUpdate;
import com.ielts.catalog.infrastructure.CatalogAdminViews.AdminQuestionDetails;
import com.ielts.catalog.infrastructure.CatalogImportService;
import com.ielts.catalog.infrastructure.ExamVersionRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * A "Choose TWO letters" answer is one combination that has to be selected in
 * full, so its key nests: {@code [["B","E"]]}. The console has to read and write
 * that shape, because getting either wrong is silent — the exam still publishes,
 * still looks complete, and marks the question wrong for everyone.
 */
@SpringBootTest
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = "ielts.admin.jwt.secret-key=integration-test-admin-jwt-secret-key-32ch")
class MultipleSelectAnswerKeyPostgreSqlIntegrationTests {

    private static final String SOURCE = """
            {
              "id": "MS-KEY-CHECK",
              "title": "Multiple select key check",
              "passages": [{
                "id": "p1", "passage_number": 1, "title": "Passage",
                "content": "First paragraph.\\n\\nSecond paragraph.",
                "question_groups": [{
                  "id": "g1", "group_order": 1, "question_type": "multiple-select",
                  "instructions": "Choose TWO letters, A-E.",
                  "questions": [{
                    "id": "q1", "question_order": 1, "text": "Which TWO?",
                    "options": [{"id":"A","label":"a"},{"id":"B","label":"b"},
                                {"id":"C","label":"c"},{"id":"D","label":"d"},{"id":"E","label":"e"}],
                    "accepted_answers": ["B", "E"]
                  }]
                }]
              }]
            }
            """;

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired
    private CatalogImportService importer;

    @Autowired
    private CatalogAdminService admin;

    @Autowired
    private ExamVersionRepository examVersions;

    @Test
    @Transactional
    @DisplayName("does not report a multiple-select key as missing when it has one")
    void doesNotReportAPresentKeyAsMissing() {
        importer.importSource(null, null, SOURCE);
        UUID examId = DeterministicId.forName("exam:MS-KEY-CHECK");
        UUID versionId = DeterministicId.forName("version:MS-KEY-CHECK");

        AdminQuestionDetails question = onlyQuestion(examId, versionId);

        assertThat(question.acceptedAnswers()).containsExactly("B", "E");
        assertThat(question.missingAnswerKey()).isFalse();
        assertThat(admin.getAllExams())
                .filteredOn(exam -> exam.code().equals("MS-KEY-CHECK"))
                .allSatisfy(exam -> assertThat(exam.missingAnswerKeyCount()).isZero());
    }

    @Test
    @Transactional
    @DisplayName("keeps the nested shape when an editor saves the key back")
    void keepsTheNestedShapeOnSave() {
        importer.importSource(null, null, SOURCE);
        UUID examId = DeterministicId.forName("exam:MS-KEY-CHECK");
        UUID versionId = DeterministicId.forName("version:MS-KEY-CHECK");
        AdminQuestionDetails before = onlyQuestion(examId, versionId);

        // What the console does when someone edits the answers of this question.
        admin.updateAnswerKeys(examId, versionId,
                List.of(new AdminAnswerKeyUpdate(before.id(), List.of("C", "D"))));

        AdminQuestionDetails after = onlyQuestion(examId, versionId);
        assertThat(after.acceptedAnswers()).containsExactly("C", "D");
        assertThat(after.missingAnswerKey()).isFalse();

        // Nested, not flat: a flat list would leave the grader with nothing to
        // match and mark every answer wrong.
        String storedKey = examVersions.findById(versionId).orElseThrow()
                .getSections().get(0).getParts().get(0).getQuestionGroups().get(0)
                .getQuestions().get(0).getAnswerKeyJson();
        assertThat(storedKey).contains("[[").contains("\"C\"").contains("\"D\"");
    }

    private AdminQuestionDetails onlyQuestion(UUID examId, UUID versionId) {
        return admin.getVersion(examId, versionId).orElseThrow()
                .sections().get(0).parts().get(0).questionGroups().get(0).questions().get(0);
    }
}
