package com.ielts.attempt;

import com.ielts.attempt.domain.AttemptMutations.AnswerMutation;
import com.ielts.attempt.domain.AttemptMutations.ReviewMutation;
import com.ielts.attempt.infrastructure.AttemptService;
import com.ielts.attempt.infrastructure.AttemptViews.AnswerBatchResult;
import com.ielts.attempt.infrastructure.AttemptViews.AttemptView;
import com.ielts.attempt.infrastructure.AttemptViews.CreateAttemptCommand;
import com.ielts.attempt.infrastructure.AttemptViews.CreateTestSessionCommand;
import com.ielts.attempt.infrastructure.AttemptViews.SaveAnswersCommand;
import com.ielts.attempt.infrastructure.AttemptViews.SubmitAttemptCommand;
import com.ielts.attempt.infrastructure.AttemptViews.SubmitAttemptResult;
import com.ielts.attempt.infrastructure.AttemptViews.TestSessionView;
import com.ielts.attempt.infrastructure.AttemptViews.AttemptHistoryEntry;
import com.ielts.attempt.infrastructure.TestSessionService;
import com.ielts.contracts.CandidatePrincipal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/**
 * The candidate's side of a sitting: create, start, answer, submit.
 *
 * <p>Signing in stays optional, so none of this requires a token. What it does
 * require is that a token, where one is presented, matches: an attempt sat by a
 * signed-in candidate answers as not-found to everyone else, so holding the id
 * is not enough to read their answers or submit their test for them.
 */
@RestController
public class AttemptController {

    public record AttemptStatusResponse(String status) {
    }

    public record ErrorResponse(String error) {
    }

    public record CreateAttemptRequest(UUID examId, UUID examVersionId, String candidateName, String sectionType) {
    }

    public record AnswerMutationRequest(UUID questionId, JsonNode value) {
    }

    public record ReviewMutationRequest(UUID questionId, boolean isFlagged) {
    }

    public record SaveAnswersRequest(
            String clientInstanceId,
            long sequence,
            List<AnswerMutationRequest> answerMutations,
            List<ReviewMutationRequest> reviewMutations) {
    }

    public record SubmitAttemptRequest(String idempotencyKey) {
    }

    public record HistoryResponse(List<AttemptHistoryEntry> attempts) {
    }

    private static UUID currentCandidateId(Authentication authentication) {
        return authentication != null && authentication.getPrincipal() instanceof CandidatePrincipal principal
                ? principal.candidateId()
                : null;
    }

    private final AttemptService attempts;
    private final TestSessionService sessions;

    public AttemptController(AttemptService attempts, TestSessionService sessions) {
        this.attempts = attempts;
        this.sessions = sessions;
    }

    @GetMapping("/api/attempts/status")
    public ResponseEntity<AttemptStatusResponse> status() {
        return ResponseEntity.ok(new AttemptStatusResponse("attempt-module-ready"));
    }

    @PostMapping("/api/attempts")
    public ResponseEntity<AttemptView> create(
            @RequestBody CreateAttemptRequest request, Authentication authentication) {
        // Signing in is optional. When someone has, the attempt is recorded
        // against them so it shows up later in their history.
        return attempts.create(new CreateAttemptCommand(
                        request.examId(),
                        request.examVersionId(),
                        request.candidateName(),
                        request.sectionType(),
                        currentCandidateId(authentication)))
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** A candidate's own attempts. Requires an account, because it is a history. */
    @GetMapping("/api/attempts/mine")
    public ResponseEntity<HistoryResponse> mine(Authentication authentication) {
        UUID candidateId = currentCandidateId(authentication);
        return candidateId == null
                ? ResponseEntity.status(HttpStatus.UNAUTHORIZED).build()
                : ResponseEntity.ok(new HistoryResponse(attempts.history(candidateId)));
    }

    @PostMapping("/api/attempts/{attemptId}/start")
    public ResponseEntity<AttemptView> start(@PathVariable UUID attemptId, Authentication authentication) {
        return attempts.start(attemptId, currentCandidateId(authentication))
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/api/attempts/{attemptId}")
    public ResponseEntity<AttemptView> get(@PathVariable UUID attemptId, Authentication authentication) {
        return attempts.get(attemptId, currentCandidateId(authentication))
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/api/attempts/{attemptId}/answers/batch")
    public ResponseEntity<?> saveAnswers(
            @PathVariable UUID attemptId,
            @RequestBody SaveAnswersRequest request,
            Authentication authentication) {
        try {
            Optional<AnswerBatchResult> result = attempts.saveAnswers(attemptId, new SaveAnswersCommand(
                    request.clientInstanceId(),
                    request.sequence(),
                    request.answerMutations() == null ? List.of() : request.answerMutations().stream()
                            .map(item -> new AnswerMutation(item.questionId(), item.value())).toList(),
                    request.reviewMutations() == null ? List.of() : request.reviewMutations().stream()
                            .map(item -> new ReviewMutation(item.questionId(), item.isFlagged())).toList()),
                    currentCandidateId(authentication));
            if (result.isEmpty()) {
                return ResponseEntity.notFound().build();
            }

            // Stale and Rejected are conflicts, not failures: the client asked to save
            // something the server has moved past, and needs to reconcile.
            String outcome = result.get().outcome();
            return "Stale".equals(outcome) || "Rejected".equals(outcome)
                    ? ResponseEntity.status(HttpStatus.CONFLICT).body(result.get())
                    : ResponseEntity.ok(result.get());
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(new ErrorResponse(exception.getMessage()));
        }
    }

    @PostMapping("/api/attempts/{attemptId}/submit")
    public ResponseEntity<?> submit(
            @PathVariable UUID attemptId,
            @RequestBody SubmitAttemptRequest request,
            Authentication authentication) {
        if (request.idempotencyKey() == null || request.idempotencyKey().isBlank()
                || request.idempotencyKey().length() > 128) {
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse("Idempotency key must contain 1-128 characters."));
        }

        Optional<SubmitAttemptResult> result =
                attempts.submit(
                        attemptId,
                        new SubmitAttemptCommand(request.idempotencyKey()),
                        currentCandidateId(authentication));
        if (result.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        String outcome = result.get().outcome();
        return "Conflict".equals(outcome) || "Rejected".equals(outcome)
                ? ResponseEntity.status(HttpStatus.CONFLICT).body(result.get())
                : ResponseEntity.ok(result.get());
    }

    @PostMapping("/api/test-sessions")
    public ResponseEntity<?> createSession(
            @RequestBody CreateTestSessionCommand command, Authentication authentication) {
        try {
            return sessions.create(command, currentCandidateId(authentication))
                    .<ResponseEntity<?>>map(ResponseEntity::ok)
                    .orElseGet(() -> ResponseEntity.badRequest()
                            .body(new ErrorResponse("The exam version has none of the requested sections.")));
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.badRequest().body(new ErrorResponse(exception.getMessage()));
        }
    }

    @GetMapping("/api/test-sessions/{sessionId}")
    public ResponseEntity<TestSessionView> session(@PathVariable UUID sessionId, Authentication authentication) {
        return sessions.get(sessionId, currentCandidateId(authentication))
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/api/test-sessions/{sessionId}/advance")
    public ResponseEntity<TestSessionView> advance(@PathVariable UUID sessionId, Authentication authentication) {
        return sessions.advance(sessionId, currentCandidateId(authentication))
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
