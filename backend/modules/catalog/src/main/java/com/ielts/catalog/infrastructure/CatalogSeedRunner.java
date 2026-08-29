package com.ielts.catalog.infrastructure;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Puts the practice exam in place on first start. Off by default in production,
 * where content arrives through the import endpoint and nothing should appear in
 * the catalog that an editor did not put there.
 */
@Component
@ConditionalOnProperty(name = "ielts.catalog.seed-enabled", havingValue = "true", matchIfMissing = true)
public class CatalogSeedRunner implements ApplicationRunner {

    private final ExamRepository exams;
    private final ExamVersionRepository examVersions;

    public CatalogSeedRunner(ExamRepository exams, ExamVersionRepository examVersions) {
        this.exams = exams;
        this.examVersions = examVersions;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        CatalogSeedData.seed(exams, examVersions);
    }
}
