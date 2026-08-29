package com.ielts.catalog;

import com.ielts.catalog.infrastructure.CatalogReadService;
import com.ielts.catalog.infrastructure.CatalogViews.ExamSummary;
import com.ielts.catalog.infrastructure.CatalogViews.ExamVersionDetails;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** The candidate-facing half of the catalog. Anonymous: no token required. */
@RestController
public class CatalogController {

    public record CatalogStatus(String status) {
    }

    private final CatalogReadService catalog;

    public CatalogController(CatalogReadService catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/api/catalog/status")
    public ResponseEntity<CatalogStatus> status() {
        return ResponseEntity.ok(new CatalogStatus("catalog-module-ready"));
    }

    @GetMapping("/api/catalog/exams")
    public ResponseEntity<List<ExamSummary>> exams() {
        return ResponseEntity.ok(catalog.getPublishedExams());
    }

    @GetMapping("/api/catalog/exams/{examId}/versions/{versionId}")
    public ResponseEntity<ExamVersionDetails> version(
            @PathVariable UUID examId,
            @PathVariable UUID versionId) {
        return catalog.getPublishedVersion(examId, versionId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
