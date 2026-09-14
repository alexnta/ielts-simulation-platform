package com.ielts.catalog;

import com.ielts.catalog.infrastructure.CatalogAdminService;
import com.ielts.catalog.infrastructure.CatalogImportService;
import com.ielts.catalog.infrastructure.CatalogImportService.CatalogImportResult;
import com.ielts.catalog.infrastructure.CatalogAdminViews.AdminAnswerKeyUpdate;
import com.ielts.catalog.infrastructure.CatalogAdminViews.AdminAnswerKeyUpdateResult;
import com.ielts.catalog.infrastructure.CatalogAdminViews.AdminDeleteResult;
import com.ielts.catalog.infrastructure.CatalogAdminViews.AdminExamSummary;
import com.ielts.catalog.infrastructure.CatalogAdminViews.AdminPublishResult;
import com.ielts.catalog.infrastructure.CatalogAdminViews.AdminRenameResult;
import com.ielts.catalog.infrastructure.CatalogAdminViews.AdminVersionDetails;
import com.ielts.catalog.infrastructure.CatalogAdminViews.PublicRequestSummary;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import com.ielts.contracts.AdminPolicies;
import com.ielts.contracts.AdminPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/**
 * The console's half of the catalog. Editing is open to Admin and Editor;
 * publishing and deleting are Admin only, because they are what a candidate
 * ends up sitting.
 */
@RestController
public class CatalogAdminController {

    public record RenameExamRequest(String code, String name) {
    }

    public record ErrorResponse(String error) {
    }

    public record ExamsResponse(List<AdminExamSummary> exams) {
    }

    public record PublicRequestsResponse(List<PublicRequestSummary> requests) {
    }

    /** The stored source, handed back verbatim as a JSON string. */
    public record SourceResponse(String sourceJson) {
    }

    public record OutcomeErrorsResponse(String outcome, List<String> errors) {
    }

    private final CatalogAdminService catalog;
    private final CatalogImportService importer;

    public CatalogAdminController(CatalogAdminService catalog, CatalogImportService importer) {
        this.catalog = catalog;
        this.importer = importer;
    }

    @PreAuthorize("hasAnyAuthority('Admin', 'Editor')")
    @PostMapping("/api/admin/catalog/imports")
    public ResponseEntity<?> importSource(@RequestBody JsonNode body) {
        String sourceJson = readImportSource(body);
        if (sourceJson == null) {
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse("Body must contain 'source' (object) or 'sourceJson' (string)."));
        }

        try {
            CatalogImportResult result = importer.importSource(
                    readOptionalString(body, "examCode"), readOptionalString(body, "examName"), sourceJson);
            // A revision is a newly created version too, so it gets the same 201.
            return "Imported".equals(result.outcome()) || "Revised".equals(result.outcome())
                    ? ResponseEntity
                            .created(URI.create("/api/admin/catalog/exams/" + result.examId()
                                    + "/versions/" + result.examVersionId()))
                            .body(result)
                    : ResponseEntity.ok(result);
        } catch (IllegalStateException | IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(new ErrorResponse(exception.getMessage()));
        }
    }

    private static String readImportSource(JsonNode body) {
        if (body == null) {
            return null;
        }

        JsonNode source = body.get("source");
        if (source != null && source.isObject()) {
            return source.toString();
        }

        JsonNode sourceJson = body.get("sourceJson");
        if (sourceJson != null && sourceJson.isString()) {
            String value = sourceJson.stringValue();
            return value.isBlank() ? null : value;
        }

        return null;
    }

    private static String readOptionalString(JsonNode body, String propertyName) {
        JsonNode value = body == null ? null : body.get(propertyName);
        return value != null && value.isString() ? value.stringValue() : null;
    }

    /**
     * Renames an exam, and moves its code if asked.
     *
     * <p>Admin only, and not Editor: the code is what a re-import matches on, so
     * moving it decides whether the next upload of a source file becomes a new
     * version of this exam or a second exam beside it. That is a catalogue
     * decision rather than a content one.
     */
    @PreAuthorize("hasAuthority('Admin')")
    @PutMapping("/api/admin/catalog/exams/{examId}")
    public ResponseEntity<?> rename(@PathVariable UUID examId, @RequestBody RenameExamRequest request) {
        AdminRenameResult result = catalog.rename(examId, request.code(), request.name());
        return switch (result.outcome()) {
            case "Renamed" -> ResponseEntity.ok(result);
            case "NotFound" -> ResponseEntity.notFound().build();
            case "Duplicate" -> ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new ErrorResponse(result.error()));
            default -> ResponseEntity.badRequest().body(new ErrorResponse(result.error()));
        };
    }

    @PreAuthorize("hasAnyAuthority('Admin', 'Editor')")
    @GetMapping("/api/admin/catalog/exams")
    public ResponseEntity<ExamsResponse> exams(org.springframework.security.core.Authentication authentication) {
        return ResponseEntity.ok(new ExamsResponse(catalog.getAllExams(isAdmin(authentication))));
    }

    @PreAuthorize("hasAnyAuthority('Admin', 'Editor')")
    @GetMapping("/api/admin/catalog/exams/{examId}/versions/{versionId}")
    public ResponseEntity<?> version(
            @PathVariable UUID examId,
            @PathVariable UUID versionId,
            org.springframework.security.core.Authentication authentication) {
        AdminVersionDetails details = catalog.getVersion(examId, versionId, isAdmin(authentication)).orElse(null);
        if (details == null) {
            return ResponseEntity.notFound().build();
        }

        // Answer keys are in this projection, so a published version is refused:
        // its keys would otherwise be readable for an exam candidates are sitting.
        return "Draft".equals(details.status())
                ? ResponseEntity.ok(details)
                : ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(new ErrorResponse("Answer keys are only exposed for draft versions."));
    }

    @PreAuthorize("hasAnyAuthority('Admin', 'Editor')")
    @PutMapping("/api/admin/catalog/exams/{examId}/versions/{versionId}/answer-keys")
    public ResponseEntity<?> updateAnswerKeys(
            @PathVariable UUID examId,
            @PathVariable UUID versionId,
            @RequestBody JsonNode body,
            org.springframework.security.core.Authentication authentication) {
        JsonNode answers = body == null ? null : body.get("answers");
        if (answers == null || !answers.isArray()) {
            return ResponseEntity.badRequest().body(new ErrorResponse("Body must contain an 'answers' array."));
        }

        List<AdminAnswerKeyUpdate> updates = new ArrayList<>();
        for (JsonNode answer : answers) {
            updates.add(toAnswerKeyUpdate(answer));
        }

        AdminAnswerKeyUpdateResult result = catalog.updateAnswerKeys(
                examId, versionId, updates, isAdmin(authentication));
        return switch (result.outcome()) {
            case "Updated" -> ResponseEntity.ok(result);
            case "NotFound" -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(new ErrorResponse(result.errors().get(0)));
            case "Immutable" -> ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(new OutcomeErrorsResponse(result.outcome(), result.errors()));
            default -> ResponseEntity.badRequest()
                    .body(new OutcomeErrorsResponse(result.outcome(), result.errors()));
        };
    }

    /**
     * The file this draft was built from, so the console can load it back into
     * the editor. Draft only, for the same reason the detail view is: a source
     * carries the answer keys.
     */
    @PreAuthorize("hasAnyAuthority('Admin', 'Editor')")
    @GetMapping("/api/admin/catalog/exams/{examId}/versions/{versionId}/source")
    public ResponseEntity<?> source(
            @PathVariable UUID examId,
            @PathVariable UUID versionId,
            org.springframework.security.core.Authentication authentication) {
        AdminVersionDetails details = catalog.getVersion(examId, versionId, isAdmin(authentication)).orElse(null);
        if (details == null) {
            return ResponseEntity.notFound().build();
        }
        if (!"Draft".equals(details.status())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(new ErrorResponse("A published version is immutable and its source is not exposed."));
        }

        String sourceJson = catalog.getDraftSource(examId, versionId, isAdmin(authentication)).orElse(null);
        if (sourceJson == null) {
            // Imported before sources were kept. Nothing can reconstruct one: the
            // ids in a source are hashed into the stored ids, and a hash has no
            // inverse. Saying so is more use than an empty editor.
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse(
                    "This version was imported before its source was kept, so it cannot be edited in place."
                            + " Upload a replacement file instead."));
        }

        return ResponseEntity.ok(new SourceResponse(sourceJson));
    }

    /** Replaces a draft's content in place, keeping its id and version number. */
    @PreAuthorize("hasAnyAuthority('Admin', 'Editor')")
    @PutMapping("/api/admin/catalog/exams/{examId}/versions/{versionId}/source")
    public ResponseEntity<?> replaceDraft(
            @PathVariable UUID examId,
            @PathVariable UUID versionId,
            @RequestBody JsonNode body,
            org.springframework.security.core.Authentication authentication) {
        String sourceJson = readImportSource(body);
        if (sourceJson == null) {
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse("Body must contain 'source' (object) or 'sourceJson' (string)."));
        }

        try {
            if (!isAdmin(authentication) && catalog.getVersion(examId, versionId, false).isEmpty()) {
                return ResponseEntity.notFound().build();
            }
            CatalogImportResult result = importer.replaceDraft(examId, versionId, sourceJson);
            return switch (result.outcome()) {
                case "Replaced" -> ResponseEntity.ok(result);
                case "NotFound" -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(new ErrorResponse("Exam version not found."));
                default -> ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(new ErrorResponse("A published exam version cannot be edited."));
            };
        } catch (IllegalStateException | IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(new ErrorResponse(exception.getMessage()));
        }
    }

    @PreAuthorize("hasAuthority('Admin')")
    @PostMapping("/api/admin/catalog/exams/{examId}/versions/{versionId}/publish")
    public ResponseEntity<?> publish(@PathVariable UUID examId, @PathVariable UUID versionId) {
        AdminPublishResult result = catalog.publish(examId, versionId, true);
        return switch (result.outcome()) {
            case "Published", "Duplicate" -> ResponseEntity.ok(result);
            case "NotFound" -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(new ErrorResponse(result.errors().get(0)));
            default -> ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                    .body(new OutcomeErrorsResponse(result.outcome(), result.errors()));
        };
    }

    @PreAuthorize("hasAuthority('Admin')")
    @GetMapping("/api/admin/catalog/publication-requests")
    public ResponseEntity<PublicRequestsResponse> publicRequests() {
        return ResponseEntity.ok(new PublicRequestsResponse(catalog.publicRequests()));
    }

    @PreAuthorize("hasAuthority('Admin')")
    @PostMapping("/api/admin/catalog/publication-requests/{examId}/approve")
    public ResponseEntity<?> approvePublicRequest(@PathVariable UUID examId) {
        AdminRenameResult result = catalog.approvePublicRequest(examId);
        return switch (result.outcome()) {
            case "Approved" -> ResponseEntity.ok(result);
            case "NotFound" -> ResponseEntity.notFound().build();
            default -> ResponseEntity.status(HttpStatus.CONFLICT).body(new ErrorResponse(result.error()));
        };
    }

    @PreAuthorize("hasAuthority('Admin')")
    @PostMapping("/api/admin/catalog/publication-requests/{examId}/reject")
    public ResponseEntity<?> rejectPublicRequest(@PathVariable UUID examId) {
        AdminRenameResult result = catalog.rejectPublicRequest(examId);
        return "Rejected".equals(result.outcome())
                ? ResponseEntity.ok(result)
                : ResponseEntity.notFound().build();
    }

    @PreAuthorize("hasAuthority('Admin')")
    @DeleteMapping("/api/admin/catalog/exams/{examId}/versions/{versionId}")
    public ResponseEntity<?> deleteDraft(@PathVariable UUID examId, @PathVariable UUID versionId) {
        AdminDeleteResult result = catalog.deleteDraft(examId, versionId);
        return switch (result.outcome()) {
            case "Deleted" -> ResponseEntity.ok(result);
            case "NotFound" -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(new ErrorResponse(result.errors().get(0)));
            default -> ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(new OutcomeErrorsResponse(result.outcome(), result.errors()));
        };
    }

    private static boolean isAdmin(org.springframework.security.core.Authentication authentication) {
        return authentication != null
                && authentication.getPrincipal() instanceof AdminPrincipal staff
                && AdminPolicies.ADMIN.equals(staff.role());
    }

    private static AdminAnswerKeyUpdate toAnswerKeyUpdate(JsonNode element) {
        List<String> acceptedAnswers = new ArrayList<>();
        JsonNode answers = element.get("acceptedAnswers");
        if (answers != null && answers.isArray()) {
            for (JsonNode answer : answers) {
                acceptedAnswers.add(answer.isString() ? answer.stringValue() : "");
            }
        }

        return new AdminAnswerKeyUpdate(UUID.fromString(element.get("questionId").stringValue()), acceptedAnswers);
    }
}
