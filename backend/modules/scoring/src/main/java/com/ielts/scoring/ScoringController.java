package com.ielts.scoring;

import com.ielts.contracts.AdminPolicies;
import com.ielts.contracts.AdminPrincipal;
import com.ielts.contracts.ClassroomMembership;
import com.ielts.contracts.ClassroomAccess;
import com.ielts.contracts.ClassActor;
import com.ielts.contracts.CandidatePrincipal;
import com.ielts.scoring.infrastructure.WritingMarkingService;
import com.ielts.scoring.infrastructure.WritingMarkingViews.WritingMarkCommand;
import com.ielts.scoring.infrastructure.WritingMarkingViews.WritingMarkResult;
import com.ielts.scoring.infrastructure.WritingMarkingViews.WritingAnnotationCommand;
import com.ielts.scoring.infrastructure.WritingMarkingViews.WritingAnnotationView;
import com.ielts.scoring.infrastructure.WritingMarkingViews.WritingQueueAttempt;
import com.ielts.scoring.infrastructure.WritingMarkingViews.WritingQueueExamOption;
import com.ielts.scoring.infrastructure.WritingMarkingViews.WritingQueuePage;
import com.ielts.scoring.infrastructure.WritingMarkingViews.WritingSubmissionDetails;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Marking is editorial work, so the queue sits behind the same policy that
 * guards content editing. Only the essay and the marker's own bands are exposed;
 * nothing here reveals an objective answer key.
 */
@RestController
public class ScoringController {

    public record ScoringStatus(String status) {
    }

    public record QueueResponse(List<WritingQueueAttempt> attempts) {
    }

    public record QueuePageResponse(
            List<WritingQueueAttempt> attempts,
            int page,
            int size,
            long totalCount,
            List<WritingQueueExamOption> examOptions) {
    }

    public record ErrorResponse(String error) {
    }

    public record OutcomeErrorsResponse(String outcome, List<String> errors) {
    }

    public record AnnotationResponse(WritingAnnotationView annotation) {
    }

    private final WritingMarkingService marking;
    private final ClassroomMembership classrooms;
    private final ClassroomAccess workspace;

    public ScoringController(WritingMarkingService marking, ClassroomMembership classrooms, ClassroomAccess workspace) {
        this.marking = marking;
        this.classrooms = classrooms;
        this.workspace = workspace;
    }

    @GetMapping("/api/scoring/status")
    public ResponseEntity<ScoringStatus> status() {
        return ResponseEntity.ok(new ScoringStatus("scoring-module-ready"));
    }

    /**
     * The queue a marker works from. {@code status} filters by task state,
     * {@code examId} narrows to one exam, and {@code q} searches the candidate
     * and exam names the queue is labelled with.
     */
    @PreAuthorize("hasAnyAuthority('Admin', 'Editor', 'Teacher')")
    @GetMapping("/api/admin/marking/writing")
    public ResponseEntity<QueueResponse> queue(
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "examId", required = false) UUID examId,
            @RequestParam(name = "q", required = false) String q) {
        // Null for staff who mark for the whole deployment; the teacher's own
        // students otherwise, and an empty set if they have none.
        return ResponseEntity.ok(new QueueResponse(marking.getQueue(status, examId, q, visibleStudents())));
    }


    /**
     * Paged queue for larger marking cohorts. Page is zero-based; size is bounded
     * so the endpoint cannot be used to recreate the old unpaged read.
     */
    @PreAuthorize("hasAnyAuthority('Admin', 'Editor', 'Teacher', 'Candidate')")
    @GetMapping({"/api/admin/marking/writing/page", "/api/workspace/marking/writing/page"})
    public ResponseEntity<?> queuePage(
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "examId", required = false) UUID examId,
            @RequestParam(name = "q", required = false) String q,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "25") int size,
            @RequestParam(name = "classId", required = false) UUID classId) {
        if (page < 0 || size < 1 || size > 100) {
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse("page must be >= 0 and size must be between 1 and 100."));
        }
        ClassActor actor = currentActor();
        if (classId != null && !workspace.canReview(classId, actor)) {
            return ResponseEntity.notFound().build();
        }
        WritingQueuePage result = classId != null
                ? marking.getQueuePageForAttempts(status, examId, q, workspace.reviewableAttempts(classId, actor), page, size)
                : actor != null && "Candidate".equals(actor.kind())
                    ? marking.getQueuePageForAttempts(status, examId, q, workspace.reviewableAttempts(actor), page, size)
                    : marking.getQueuePage(status, examId, q, visibleStudents(), page, size);
        return ResponseEntity.ok(new QueuePageResponse(
                result.attempts(), result.page(), result.size(), result.totalCount(), result.examOptions()));
    }

    @PreAuthorize("hasAnyAuthority('Admin', 'Editor', 'Teacher', 'Candidate')")
    @GetMapping({"/api/admin/marking/writing/{id}", "/api/workspace/marking/writing/{id}"})
    public ResponseEntity<WritingSubmissionDetails> get(@PathVariable UUID id) {
        if (mayNotMark(id)) {
            return ResponseEntity.notFound().build();
        }
        return marking.get(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PreAuthorize("hasAnyAuthority('Admin', 'Editor', 'Teacher', 'Candidate')")
    @PutMapping({"/api/admin/marking/writing/{id}", "/api/workspace/marking/writing/{id}"})
    public ResponseEntity<?> mark(@PathVariable UUID id, @RequestBody WritingMarkCommand command) {
        if (mayNotMark(id)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(new ErrorResponse("No essay is waiting under that id."));
        }
        WritingMarkResult result = marking.mark(id, command, currentMarker());
        return switch (result.outcome()) {
            case "Marked" -> ResponseEntity.ok(result);
            case "NotFound" -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(new ErrorResponse(result.errors().get(0)));
            default -> ResponseEntity.badRequest()
                    .body(new OutcomeErrorsResponse(result.outcome(), result.errors()));
        };
    }

    /** Adds one note against a quoted piece of an essay. */
    @PreAuthorize("hasAnyAuthority('Admin', 'Editor', 'Teacher', 'Candidate')")
    @PostMapping({"/api/admin/marking/writing/{id}/annotations", "/api/workspace/marking/writing/{id}/annotations"})
    public ResponseEntity<?> annotate(@PathVariable UUID id, @RequestBody WritingAnnotationCommand command) {
        if (mayNotMark(id)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(new ErrorResponse("No essay is waiting under that id."));
        }
        if (command == null || isBlank(command.quote()) || isBlank(command.comment())) {
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse("An annotation needs both a quote from the essay and a comment."));
        }

        return marking.annotate(id, command, currentMarker())
                .<ResponseEntity<?>>map(saved -> ResponseEntity.ok(new AnnotationResponse(saved)))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(new ErrorResponse("Writing submission not found.")));
    }

    @PreAuthorize("hasAnyAuthority('Admin', 'Editor', 'Teacher', 'Candidate')")
    @DeleteMapping({"/api/admin/marking/writing/{id}/annotations/{annotationId}", "/api/workspace/marking/writing/{id}/annotations/{annotationId}"})
    public ResponseEntity<?> removeAnnotation(@PathVariable UUID id, @PathVariable UUID annotationId) {
        if (mayNotMark(id)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse("Annotation not found."));
        }
        return marking.removeAnnotation(id, annotationId)
                ? ResponseEntity.noContent().build()
                : ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse("Annotation not found."));
    }

    /**
     * Which students the caller may see, or null for staff who mark for the whole
     * deployment. An empty set is a real answer — a teacher with no class has an
     * empty queue — and must not be confused with the null that means everything.
     */
    private Set<UUID> visibleStudents() {
        AdminPrincipal staff = currentStaff();
        return staff != null && AdminPolicies.TEACHER.equals(staff.role())
                ? classrooms.studentsOf(staff.userId())
                : null;
    }

    /**
     * A teacher may only open, mark and annotate the papers of their own
     * students. Answering not-found rather than forbidden keeps a submission id
     * that is wrong indistinguishable from one that belongs to another class.
     */
    private boolean mayNotMark(UUID submissionId) {
        ClassActor actor = currentActor();
        if (actor == null) return true;
        if ("Candidate".equals(actor.kind())) {
            Set<UUID> allowed = workspace.reviewableAttempts(actor);
            return marking.attemptIdOf(submissionId).map(id -> !allowed.contains(id)).orElse(true);
        }
        AdminPrincipal staff = currentStaff();
        if (staff == null) return true;
        if (!AdminPolicies.TEACHER.equals(staff.role())) return false;
        return marking.candidateIdOf(submissionId)
                .map(student -> !classrooms.teaches(staff.userId(), student))
                .orElse(true);
    }

    private static ClassActor currentActor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return ClassActor.fromPrincipal(authentication == null ? null : authentication.getPrincipal());
    }

    private static AdminPrincipal currentStaff() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof AdminPrincipal principal
                ? principal
                : null;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /**
     * Recorded against the mark so a band can be traced to the person who gave it.
     * The email, not the id, because a human reads this.
     */
    private static String currentMarker() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AdminPrincipal principal
                && principal.email() != null) {
            return principal.email();
        }
        if (authentication != null && authentication.getPrincipal() instanceof CandidatePrincipal candidate) {
            return candidate.email();
        }
        return "unknown";
    }
}
