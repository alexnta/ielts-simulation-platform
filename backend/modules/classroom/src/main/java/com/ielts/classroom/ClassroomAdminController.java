package com.ielts.classroom;

import com.ielts.classroom.infrastructure.ClassroomService;
import com.ielts.classroom.infrastructure.ClassroomViews.AssignRequest;
import com.ielts.classroom.infrastructure.ClassroomViews.ClassSummary;
import com.ielts.classroom.infrastructure.ClassroomViews.CreateClassRequest;
import com.ielts.classroom.infrastructure.ClassroomViews.ErrorResponse;
import com.ielts.classroom.infrastructure.ClassroomViews.RenameClassRequest;
import com.ielts.contracts.AdminPolicies;
import com.ielts.contracts.AdminPrincipal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * The teacher's side of a class.
 *
 * <p>Editor is deliberately not here. An Editor prepares content; running a
 * class is a different job, and giving every content editor sight of every
 * student's results would be the kind of widening this module exists to undo.
 *
 * <p>A class somebody else teaches answers not-found rather than forbidden, the
 * same way another candidate's attempt does: a caller must not be able to tell a
 * class id that is wrong from one that is simply not theirs.
 */
@RestController
public class ClassroomAdminController {

    public record ArchiveRequest(boolean archived) {
    }

    private final ClassroomService classrooms;

    public ClassroomAdminController(ClassroomService classrooms) {
        this.classrooms = classrooms;
    }

    @PreAuthorize("hasAnyAuthority('Admin', 'Teacher')")
    @PostMapping("/api/admin/classes")
    public ResponseEntity<?> create(@RequestBody CreateClassRequest request, Authentication authentication) {
        Optional<AdminPrincipal> staff = principal(authentication);
        if (staff.isEmpty()) {
            return ResponseEntity.status(401).build();
        }
        try {
            return ResponseEntity.ok(classrooms.create(staff.get().userId(), request.name()));
        } catch (IllegalArgumentException invalid) {
            return ResponseEntity.badRequest().body(new ErrorResponse(invalid.getMessage()));
        }
    }

    @PreAuthorize("hasAnyAuthority('Admin', 'Teacher')")
    @GetMapping("/api/admin/classes")
    public ResponseEntity<List<ClassSummary>> list(Authentication authentication) {
        Optional<AdminPrincipal> staff = principal(authentication);
        if (staff.isEmpty()) {
            return ResponseEntity.status(401).build();
        }
        // An administrator sees every class, because supporting a teacher means
        // being able to find theirs. A teacher sees their own.
        return ResponseEntity.ok(isAdmin(staff.get())
                ? classrooms.all()
                : classrooms.forTeacher(staff.get().userId()));
    }

    @PreAuthorize("hasAnyAuthority('Admin', 'Teacher')")
    @GetMapping("/api/admin/classes/{classId}")
    public ResponseEntity<?> details(@PathVariable UUID classId, Authentication authentication) {
        if (mayNotManage(classId, authentication)) {
            return ResponseEntity.notFound().build();
        }
        return classrooms.details(classId)
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PreAuthorize("hasAnyAuthority('Admin', 'Teacher')")
    @GetMapping("/api/admin/classes/{classId}/results")
    public ResponseEntity<?> results(@PathVariable UUID classId, Authentication authentication) {
        if (mayNotManage(classId, authentication)) {
            return ResponseEntity.notFound().build();
        }
        return classrooms.results(classId)
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PreAuthorize("hasAnyAuthority('Admin', 'Teacher')")
    @PutMapping("/api/admin/classes/{classId}")
    public ResponseEntity<?> rename(
            @PathVariable UUID classId, @RequestBody RenameClassRequest request, Authentication authentication) {
        if (mayNotManage(classId, authentication)) {
            return ResponseEntity.notFound().build();
        }
        try {
            return classrooms.rename(classId, request.name())
                    .<ResponseEntity<?>>map(ResponseEntity::ok)
                    .orElseGet(() -> ResponseEntity.notFound().build());
        } catch (IllegalArgumentException invalid) {
            return ResponseEntity.badRequest().body(new ErrorResponse(invalid.getMessage()));
        }
    }

    @PreAuthorize("hasAnyAuthority('Admin', 'Teacher')")
    @PostMapping("/api/admin/classes/{classId}/join-code")
    public ResponseEntity<?> rotateJoinCode(@PathVariable UUID classId, Authentication authentication) {
        if (mayNotManage(classId, authentication)) {
            return ResponseEntity.notFound().build();
        }
        return classrooms.rotateJoinCode(classId)
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PreAuthorize("hasAnyAuthority('Admin', 'Teacher')")
    @PutMapping("/api/admin/classes/{classId}/archived")
    public ResponseEntity<?> setArchived(
            @PathVariable UUID classId, @RequestBody ArchiveRequest request, Authentication authentication) {
        if (mayNotManage(classId, authentication)) {
            return ResponseEntity.notFound().build();
        }
        return classrooms.setArchived(classId, request.archived())
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PreAuthorize("hasAnyAuthority('Admin', 'Teacher')")
    @PostMapping("/api/admin/classes/{classId}/assignments")
    public ResponseEntity<?> assign(
            @PathVariable UUID classId, @RequestBody AssignRequest request, Authentication authentication) {
        Optional<AdminPrincipal> staff = principal(authentication);
        if (staff.isEmpty() || mayNotManage(classId, authentication)) {
            return ResponseEntity.notFound().build();
        }
        if (request.examId() == null || request.examVersionId() == null) {
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse("An exam and the version to set are both required."));
        }
        return classrooms.assign(classId, request.examId(), request.examVersionId(), staff.get().userId())
                ? ResponseEntity.noContent().build()
                : ResponseEntity.notFound().build();
    }

    @PreAuthorize("hasAnyAuthority('Admin', 'Teacher')")
    @DeleteMapping("/api/admin/classes/{classId}/assignments/{examVersionId}")
    public ResponseEntity<?> unassign(
            @PathVariable UUID classId, @PathVariable UUID examVersionId, Authentication authentication) {
        if (mayNotManage(classId, authentication)) {
            return ResponseEntity.notFound().build();
        }
        classrooms.unassign(classId, examVersionId);
        return ResponseEntity.noContent().build();
    }

    @PreAuthorize("hasAnyAuthority('Admin', 'Teacher')")
    @DeleteMapping("/api/admin/classes/{classId}/students/{candidateId}")
    public ResponseEntity<?> removeStudent(
            @PathVariable UUID classId, @PathVariable UUID candidateId, Authentication authentication) {
        if (mayNotManage(classId, authentication)) {
            return ResponseEntity.notFound().build();
        }
        classrooms.removeStudent(classId, candidateId);
        return ResponseEntity.noContent().build();
    }

    private boolean mayNotManage(UUID classId, Authentication authentication) {
        Optional<AdminPrincipal> staff = principal(authentication);
        if (staff.isEmpty()) {
            return true;
        }
        if (isAdmin(staff.get())) {
            return false;
        }
        return !classrooms.ownerOf(classId)
                .map(owner -> owner.equals(staff.get().userId()))
                .orElse(false);
    }

    private static boolean isAdmin(AdminPrincipal staff) {
        return AdminPolicies.ADMIN.equals(staff.role());
    }

    private static Optional<AdminPrincipal> principal(Authentication authentication) {
        return authentication != null && authentication.getPrincipal() instanceof AdminPrincipal staff
                ? Optional.of(staff)
                : Optional.empty();
    }
}
