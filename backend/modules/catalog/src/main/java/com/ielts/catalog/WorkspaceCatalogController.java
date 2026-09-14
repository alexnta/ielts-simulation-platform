package com.ielts.catalog;

import com.ielts.catalog.infrastructure.CatalogAdminViews.AdminPublishResult;
import com.ielts.catalog.infrastructure.CatalogImportService.CatalogImportResult;
import com.ielts.catalog.infrastructure.CatalogViews.ExamSummary;
import com.ielts.catalog.infrastructure.WorkspaceCatalogService;
import com.ielts.catalog.infrastructure.WorkspaceCatalogService.SourceResponse;
import com.ielts.catalog.infrastructure.WorkspaceCatalogService.SaveSourceResult;
import com.ielts.contracts.ClassActor;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
public class WorkspaceCatalogController {

    public record ImportRequest(String name, JsonNode source, String sourceJson, String expectedRevision) {
    }

    public record PapersResponse(List<ExamSummary> papers) {
    }

    public record OutcomeResponse(String outcome) {
    }

    public record ErrorResponse(String error) {
    }

    private final WorkspaceCatalogService catalog;

    public WorkspaceCatalogController(WorkspaceCatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/api/workspace/classes/{classId}/papers")
    public ResponseEntity<?> papers(@PathVariable UUID classId, Authentication authentication) {
        ClassActor actor = actor(authentication);
        if (actor == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return catalog.papers(classId, actor)
                .<ResponseEntity<?>>map(papers -> ResponseEntity.ok(new PapersResponse(papers)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/api/workspace/classes/{classId}/papers/imports")
    public ResponseEntity<?> importSource(
            @PathVariable UUID classId, @RequestBody ImportRequest request, Authentication authentication) {
        ClassActor actor = actor(authentication);
        if (actor == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        String sourceJson = readImportSource(request);
        if (sourceJson == null) {
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse("Body must contain 'source' (object) or 'sourceJson' (string)."));
        }
        try {
            return catalog.importSource(classId, actor, request == null ? null : request.name(), sourceJson)
                    .<ResponseEntity<?>>map(result -> ResponseEntity
                            .created(URI.create("/api/workspace/classes/" + classId + "/papers/"
                                    + result.examId() + "/versions/" + result.examVersionId()))
                            .body(result))
                    .orElseGet(() -> ResponseEntity.notFound().build());
        } catch (IllegalArgumentException | IllegalStateException exception) {
            return ResponseEntity.badRequest().body(new ErrorResponse(exception.getMessage()));
        }
    }

    @GetMapping("/api/workspace/classes/{classId}/papers/{examId}/versions/{versionId}/source")
    public ResponseEntity<?> source(
            @PathVariable UUID classId,
            @PathVariable UUID examId,
            @PathVariable UUID versionId,
            Authentication authentication) {
        ClassActor actor = actor(authentication);
        if (actor == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return catalog.source(classId, actor, examId, versionId)
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PutMapping("/api/workspace/classes/{classId}/papers/{examId}/versions/{versionId}/source")
    public ResponseEntity<?> replaceSource(
            @PathVariable UUID classId,
            @PathVariable UUID examId,
            @PathVariable UUID versionId,
            @RequestBody ImportRequest request,
            Authentication authentication) {
        ClassActor actor = actor(authentication);
        if (actor == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        String sourceJson = readImportSource(request);
        if (sourceJson == null) {
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse("Body must contain 'source' (object) or 'sourceJson' (string)."));
        }
        try {
            return catalog.replaceSource(
                            classId, actor, examId, versionId, sourceJson, request.expectedRevision())
                    .<ResponseEntity<?>>map(result -> switch (result.importResult().outcome()) {
                        case "Replaced" -> ResponseEntity.ok(result);
                        case "MissingRevision" -> ResponseEntity.status(HttpStatus.PRECONDITION_REQUIRED)
                                .body(new ErrorResponse("expectedRevision is required."));
                        case "StaleRevision" -> ResponseEntity.status(HttpStatus.CONFLICT).body(result);
                        case "NotFound" -> ResponseEntity.notFound().build();
                        default -> ResponseEntity.status(HttpStatus.FORBIDDEN)
                                .body(new ErrorResponse("A published or public exam version cannot be edited here."));
                    })
                    .orElseGet(() -> ResponseEntity.notFound().build());
        } catch (IllegalArgumentException | IllegalStateException exception) {
            return ResponseEntity.badRequest().body(new ErrorResponse(exception.getMessage()));
        }
    }

    @PostMapping("/api/workspace/classes/{classId}/papers/{examId}/versions/{versionId}/publish-private")
    public ResponseEntity<?> publishPrivate(
            @PathVariable UUID classId,
            @PathVariable UUID examId,
            @PathVariable UUID versionId,
            Authentication authentication) {
        ClassActor actor = actor(authentication);
        if (actor == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return catalog.publishPrivate(classId, actor, examId, versionId)
                .<ResponseEntity<?>>map(result -> switch (result.outcome()) {
                    case "Published", "Duplicate" -> ResponseEntity.ok(result);
                    case "NotFound" -> ResponseEntity.notFound().build();
                    default -> ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(result);
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/api/workspace/classes/{classId}/papers/{examId}/versions/{versionId}/request-public")
    public ResponseEntity<?> requestPublic(
            @PathVariable UUID classId,
            @PathVariable UUID examId,
            @PathVariable UUID versionId,
            Authentication authentication) {
        ClassActor actor = actor(authentication);
        if (actor == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return catalog.requestPublic(classId, actor, examId, versionId)
                .<ResponseEntity<?>>map(outcome -> switch (outcome) {
                    case "Pending" -> ResponseEntity.ok(new OutcomeResponse(outcome));
                    case "Draft" -> ResponseEntity.status(HttpStatus.CONFLICT)
                            .body(new ErrorResponse("Publish the class paper before requesting public approval."));
                    default -> ResponseEntity.notFound().build();
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/api/workspace/classes/{classId}/papers/{examId}/versions/{versionId}/copy")
    public ResponseEntity<?> copy(
            @PathVariable UUID classId,
            @PathVariable UUID examId,
            @PathVariable UUID versionId,
            Authentication authentication) {
        ClassActor actor = actor(authentication);
        if (actor == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        return catalog.copyPublic(classId, actor, examId, versionId)
                .<ResponseEntity<?>>map(result -> switch (result.outcome()) {
                    case "Imported" -> ResponseEntity.created(URI.create("/api/workspace/classes/" + classId
                                    + "/papers/" + result.examId() + "/versions/" + result.examVersionId()))
                            .body(result);
                    case "SourceUnavailable" -> ResponseEntity.status(HttpStatus.CONFLICT)
                            .body(new ErrorResponse("This public paper has no editable source. Create a new class paper instead."));
                    default -> ResponseEntity.notFound().build();
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private static String readImportSource(ImportRequest request) {
        if (request == null) {
            return null;
        }
        if (request.source() != null && request.source().isObject()) {
            return request.source().toString();
        }
        return request.sourceJson() == null || request.sourceJson().isBlank() ? null : request.sourceJson();
    }

    private static ClassActor actor(Authentication authentication) {
        return authentication == null ? null : ClassActor.fromPrincipal(authentication.getPrincipal());
    }
}
