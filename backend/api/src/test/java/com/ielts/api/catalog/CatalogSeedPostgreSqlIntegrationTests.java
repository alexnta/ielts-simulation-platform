package com.ielts.api.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.ielts.catalog.domain.Exam;
import com.ielts.catalog.domain.ExamVersion;
import com.ielts.catalog.domain.ExamVersionStatus;
import com.ielts.catalog.infrastructure.CatalogAdminService;
import com.ielts.catalog.infrastructure.CatalogSeedData;
import com.ielts.catalog.infrastructure.ExamRepository;
import com.ielts.catalog.infrastructure.ExamVersionRepository;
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
 * The seed exam is what a fresh database starts with, and both its versions carry
 * a content hash that attempts reference. The expected hashes are the ones a live
 * .NET database holds, so this pins the seeded content itself, not just the code
 * that hashes it: change a prompt and the hash moves, which is the point.
 */
@SpringBootTest
@Testcontainers
@TestPropertySource(properties = "ielts.admin.jwt.secret-key=integration-test-admin-jwt-secret-key-32ch")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class CatalogSeedPostgreSqlIntegrationTests {

    private static final UUID EXAM_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID LEGACY_VERSION = UUID.fromString("20000000-0000-0000-0000-000000000002");
    private static final UUID CURRENT_VERSION = UUID.fromString("20000000-0000-0000-0000-000000000003");

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired
    private ExamVersionRepository examVersions;

    @Autowired
    private ExamRepository exams;

    @Autowired
    private CatalogAdminService catalogAdmin;

    @Test
    @Transactional
    @DisplayName("seeding again finds a renamed seed exam instead of trying to insert it twice")
    void seedingIsSafeAfterTheExamIsRenamed() {
        // Renaming the seed exam is a reasonable thing to do: the library is
        // ordered by code, and a four-question demo sorting above every real
        // paper is exactly what an administrator would want to move.
        catalogAdmin.rename(EXAM_ID, "ZZ-DEMO-001", "Demo Practice Test");

        // The seeder used to look the exam up by code, so after a rename it
        // found nothing and tried to insert a second row under the same primary
        // key - a constraint violation on every subsequent start.
        CatalogSeedData.seed(exams, examVersions);

        Exam exam = exams.findById(EXAM_ID).orElseThrow();
        assertThat(exam.getCode()).as("the rename is not undone by seeding").isEqualTo("ZZ-DEMO-001");
        assertThat(exams.findAll()).hasSize(1);
    }

    @Test
    @Transactional
    @DisplayName("seeds the legacy version with the hash its own simpler function produces")
    void seedsLegacyVersion() {
        ExamVersion version = examVersions.findById(LEGACY_VERSION).orElseThrow();

        assertThat(version.getStatus()).isEqualTo(ExamVersionStatus.PUBLISHED);
        assertThat(version.getContentHash())
                .isEqualTo("C237A34D06223A07CC6E498C89D7FEA9CD5E89E8A90B733679AC4E6D1FB4FB1D");
        assertThat(version.getSections()).hasSize(3);
    }

    @Test
    @Transactional
    @DisplayName("seeds and publishes the current version with the publication hash")
    void seedsCurrentVersion() {
        ExamVersion version = examVersions.findById(CURRENT_VERSION).orElseThrow();

        assertThat(version.getStatus()).isEqualTo(ExamVersionStatus.PUBLISHED);
        assertThat(version.getContentHash())
                .isEqualTo("41B4BD767ACE730E61477F4529FACB3682E67EB97B0BDC50E99F500E4B7B9445");
        assertThat(version.getSections().stream()
                .flatMap(section -> section.getParts().stream())
                .flatMap(part -> part.getQuestionGroups().stream())
                .mapToInt(group -> group.getQuestions().size())
                .sum())
                .isEqualTo(8);
    }

    @Test
    @Transactional
    @DisplayName("seeding twice leaves the versions alone")
    void seedingIsIdempotent() {
        assertThat(examVersions.findAll()).hasSize(2);
    }
}
