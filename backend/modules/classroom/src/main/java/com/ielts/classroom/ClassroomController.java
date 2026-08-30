package com.ielts.classroom;

import com.ielts.classroom.infrastructure.ClassroomService;
import com.ielts.classroom.infrastructure.ClassroomViews.ErrorResponse;
import com.ielts.classroom.infrastructure.ClassroomViews.JoinRequest;
import com.ielts.classroom.infrastructure.ClassroomViews.StudentClassView;
import com.ielts.contracts.CandidatePrincipal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * The student's side of a class.
 *
 * <p>Both endpoints need a signed-in candidate, and that is the one place the
 * classroom and the open library part company: sitting a test without an account
 * still works and always will, but a class is a list of people, and an anonymous
 * attempt belongs to nobody who could be on it.
 */
@RestController
public class ClassroomController {

    private final ClassroomService classrooms;

    public ClassroomController(ClassroomService classrooms) {
        this.classrooms = classrooms;
    }

    @PostMapping("/api/classes/join")
    public ResponseEntity<?> join(@RequestBody JoinRequest request, Authentication authentication) {
        Optional<UUID> candidateId = currentCandidateId(authentication);
        if (candidateId.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (request == null || request.joinCode() == null || request.joinCode().isBlank()) {
            return ResponseEntity.badRequest().body(new ErrorResponse("A class code is required."));
        }

        // One message for a code that never existed and a class that has been
        // archived. Which of the two it was is not the caller's business, and
        // telling them apart would turn this into a way to test codes.
        return classrooms.join(candidateId.get(), request.joinCode())
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.badRequest()
                        .body(new ErrorResponse("That class code is not open for joining.")));
    }

    @GetMapping("/api/classes/mine")
    public ResponseEntity<List<StudentClassView>> mine(Authentication authentication) {
        return currentCandidateId(authentication)
                .map(candidateId -> ResponseEntity.ok(classrooms.forStudent(candidateId)))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).build());
    }

    private static Optional<UUID> currentCandidateId(Authentication authentication) {
        return authentication != null && authentication.getPrincipal() instanceof CandidatePrincipal principal
                ? Optional.of(principal.candidateId())
                : Optional.empty();
    }
}
