package com.ielts.api.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.ielts.catalog.domain.CatalogContentHash;
import com.ielts.catalog.domain.ExamVersion;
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
 * The content hash is what ties a submitted attempt to the exact material it was
 * sat against, so the Java host must compute the same hash the .NET host did for
 * content already stored. Two things could silently break that, and real exam
 * content exercises both: .NET orders Guids differently from Java, and .NET
 * escapes more characters in JSON than any Java library does.
 *
 * <p>The fixture is real published content copied out of a running .NET
 * database, its stored hashes included.
 */
@SpringBootTest
@Testcontainers
@TestPropertySource(properties = {
        "ielts.admin.jwt.secret-key=integration-test-admin-jwt-secret-key-32ch",
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=none"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class CatalogContentHashCompatibilityTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine")
            .withInitScript("catalog-dotnet-fixture.sql");

    /**
     * The one version in the fixture whose stored hash did not come from the
     * publication path: the seed writes this legacy version's hash with a
     * simpler function of its own, so recomputing it here would rightly differ.
     */
    private static final UUID LEGACY_SEEDED_VERSION = UUID.fromString("20000000-0000-0000-0000-000000000002");

    @Autowired
    private ExamVersionRepository examVersions;

    @Test
    @Transactional
    @DisplayName("recomputes the hash the .NET host stored, for every version in the fixture")
    void recomputesTheHashTheDotNetHostStored() {
        List<ExamVersion> versions = examVersions.findAll();
        assertThat(versions).as("fixture should carry the copied .NET versions").hasSize(6);

        List<ExamVersion> published = versions.stream()
                .filter(version -> !version.getId().equals(LEGACY_SEEDED_VERSION))
                .toList();
        assertThat(published).hasSize(5);

        for (ExamVersion version : published) {
            assertThat(CatalogContentHash.compute(version))
                    .as("content hash for %s version %s", version.getExam().getCode(), version.getVersionNumber())
                    .isEqualTo(version.getContentHash());
        }
    }
}
