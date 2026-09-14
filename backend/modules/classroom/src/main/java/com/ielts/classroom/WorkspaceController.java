package com.ielts.classroom;

import com.ielts.classroom.domain.ClassMember;
import com.ielts.classroom.infrastructure.ClassroomService;
import com.ielts.classroom.infrastructure.ClassroomViews.AssignRequest;
import com.ielts.classroom.infrastructure.ClassroomViews.ChangeRoleRequest;
import com.ielts.classroom.infrastructure.ClassroomViews.CreateClassRequest;
import com.ielts.classroom.infrastructure.ClassroomViews.ErrorResponse;
import com.ielts.classroom.infrastructure.ClassroomViews.InviteRequest;
import com.ielts.classroom.infrastructure.ClassroomViews.TokenRequest;
import com.ielts.classroom.infrastructure.ClassroomViews.WorkspaceClassSummary;
import com.ielts.contracts.ClassActor;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Signed-in main-site class workspace for candidate and legacy staff actors. */
@RestController
public class WorkspaceController {

    private final ClassroomService classrooms;

    public WorkspaceController(ClassroomService classrooms) {
        this.classrooms = classrooms;
    }

    @GetMapping("/api/workspace/classes")
    public ResponseEntity<List<WorkspaceClassSummary>> list(Authentication authentication) {
        Optional<ClassActor> actor = actor(authentication);
        return actor.map(classActor -> ResponseEntity.ok(classrooms.workspaceClasses(classActor)))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).build());
    }

    @PostMapping("/api/workspace/classes")
    public ResponseEntity<?> create(@RequestBody CreateClassRequest request, Authentication authentication) {
        Optional<ClassActor> actor = actor(authentication);
        if (actor.isEmpty()) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        try {
            return ResponseEntity.ok(classrooms.createWorkspace(actor.get(), request.name()));
        } catch (IllegalArgumentException invalid) {
            return ResponseEntity.badRequest().body(new ErrorResponse(invalid.getMessage()));
        }
    }

    @GetMapping("/api/workspace/classes/{classId}")
    public ResponseEntity<?> details(@PathVariable UUID classId, Authentication authentication) {
        Optional<ClassActor> actor = actor(authentication);
        if (actor.isEmpty()) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        return classrooms.workspaceDetails(classId, actor.get())
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/api/workspace/classes/{classId}/invitations")
    public ResponseEntity<?> invite(@PathVariable UUID classId, @RequestBody InviteRequest request,
            Authentication authentication) {
        Optional<ClassActor> actor = actor(authentication);
        if (actor.isEmpty()) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        try {
            return classrooms.invite(classId, request.role(), actor.get())
                    .<ResponseEntity<?>>map(ResponseEntity::ok)
                    .orElseGet(() -> ResponseEntity.status(HttpStatus.FORBIDDEN).build());
        } catch (IllegalArgumentException invalid) {
            return ResponseEntity.badRequest().body(new ErrorResponse(invalid.getMessage()));
        }
    }


    @GetMapping("/api/workspace/classes/{classId}/invitations")
    public ResponseEntity<?> invitations(@PathVariable UUID classId, Authentication authentication) {
        Optional<ClassActor> actor = actor(authentication);
        if (actor.isEmpty()) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        List<?> items = classrooms.invitations(classId, actor.get());
        return items.isEmpty() && !classrooms.canManageExisting(classId, actor.get())
                ? ResponseEntity.status(HttpStatus.FORBIDDEN).build()
                : ResponseEntity.ok(items);
    }

    @DeleteMapping("/api/workspace/classes/{classId}/invitations/{invitationId}")
    public ResponseEntity<?> revokeInvitation(@PathVariable UUID classId, @PathVariable UUID invitationId,
            Authentication authentication) {
        Optional<ClassActor> actor = actor(authentication);
        if (actor.isEmpty()) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        return classrooms.revokeInvitation(classId, invitationId, actor.get())
                ? ResponseEntity.noContent().build()
                : ResponseEntity.status(HttpStatus.FORBIDDEN).build();
    }

    @PostMapping("/api/workspace/invitations/preview")
    public ResponseEntity<?> preview(@RequestBody TokenRequest request, Authentication authentication) {
        if (actor(authentication).isEmpty()) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        return classrooms.previewInvitation(request.token())
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/api/workspace/invitations/accept")
    public ResponseEntity<?> accept(@RequestBody TokenRequest request, Authentication authentication) {
        Optional<ClassActor> actor = actor(authentication);
        if (actor.isEmpty()) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        return classrooms.acceptInvitation(request.token(), actor.get())
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(HttpStatus.GONE).build());
    }

    @PutMapping("/api/workspace/classes/{classId}/members/{actorKind}/{actorId}/role")
    public ResponseEntity<?> role(@PathVariable UUID classId, @PathVariable String actorKind, @PathVariable UUID actorId,
            @RequestBody ChangeRoleRequest request, Authentication authentication) {
        Optional<ClassActor> actor = actor(authentication);
        if (actor.isEmpty()) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        try {
            return classrooms.changeRole(classId, ClassMember.requireKind(actorKind), actorId, request.role(), actor.get())
                    ? ResponseEntity.noContent().build()
                    : ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        } catch (IllegalArgumentException invalid) {
            return ResponseEntity.badRequest().body(new ErrorResponse(invalid.getMessage()));
        }
    }

    @DeleteMapping("/api/workspace/classes/{classId}/members/{actorKind}/{actorId}")
    public ResponseEntity<?> remove(@PathVariable UUID classId, @PathVariable String actorKind, @PathVariable UUID actorId,
            Authentication authentication) {
        Optional<ClassActor> actor = actor(authentication);
        if (actor.isEmpty()) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        try {
            return classrooms.removeMember(classId, ClassMember.requireKind(actorKind), actorId, actor.get())
                    ? ResponseEntity.noContent().build()
                    : ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        } catch (IllegalArgumentException invalid) {
            return ResponseEntity.badRequest().body(new ErrorResponse(invalid.getMessage()));
        }
    }

    @PostMapping("/api/workspace/classes/{classId}/assignments")
    public ResponseEntity<?> assign(@PathVariable UUID classId, @RequestBody AssignRequest request,
            Authentication authentication) {
        Optional<ClassActor> actor = actor(authentication);
        if (actor.isEmpty()) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        if (request.examId() == null || request.examVersionId() == null) {
            return ResponseEntity.badRequest().body(new ErrorResponse("An exam and the version to set are both required."));
        }
        return classrooms.assign(classId, request.examId(), request.examVersionId(), actor.get())
                ? ResponseEntity.noContent().build()
                : ResponseEntity.status(HttpStatus.FORBIDDEN).build();
    }

    @DeleteMapping("/api/workspace/classes/{classId}/assignments/{examVersionId}")
    public ResponseEntity<?> unassign(@PathVariable UUID classId, @PathVariable UUID examVersionId,
            Authentication authentication) {
        Optional<ClassActor> actor = actor(authentication);
        if (actor.isEmpty()) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        return classrooms.unassign(classId, examVersionId, actor.get())
                ? ResponseEntity.noContent().build()
                : ResponseEntity.status(HttpStatus.FORBIDDEN).build();
    }

    @GetMapping("/api/workspace/classes/{classId}/results")
    public ResponseEntity<?> results(@PathVariable UUID classId, Authentication authentication) {
        Optional<ClassActor> actor = actor(authentication);
        if (actor.isEmpty()) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        if (!classrooms.canReview(classId, actor.get())) return ResponseEntity.notFound().build();
        return classrooms.results(classId).<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private static Optional<ClassActor> actor(Authentication authentication) {
        return Optional.ofNullable(ClassActor.fromPrincipal(authentication == null ? null : authentication.getPrincipal()));
    }
}
