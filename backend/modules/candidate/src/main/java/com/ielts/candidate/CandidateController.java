package com.ielts.candidate;

import com.ielts.candidate.infrastructure.CandidateAccountService;
import com.ielts.candidate.infrastructure.CandidateGoogleProperties;
import com.ielts.candidate.infrastructure.PasswordResetService;
import com.ielts.candidate.infrastructure.CandidateViews.AuthProviders;
import com.ielts.candidate.infrastructure.CandidateViews.CandidateSummary;
import com.ielts.candidate.infrastructure.CandidateViews.ChangePasswordRequest;
import com.ielts.candidate.infrastructure.CandidateViews.ForgotPasswordRequest;
import com.ielts.candidate.infrastructure.CandidateViews.GoogleLoginRequest;
import com.ielts.candidate.infrastructure.CandidateViews.ResetPasswordRequest;
import com.ielts.candidate.infrastructure.CandidateViews.LoginRequest;
import com.ielts.candidate.infrastructure.CandidateViews.RegisterRequest;
import com.ielts.candidate.infrastructure.CandidateViews.RegisterResult;
import com.ielts.candidate.infrastructure.CandidateViews.RenameRequest;
import com.ielts.candidate.infrastructure.CandidateViews.SignInResult;
import com.ielts.contracts.CandidatePrincipal;
import java.net.URI;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Candidate accounts. Registration is open — the platform is a practice tool,
 * not a gate — but an account is never required to sit a test: an anonymous
 * attempt still works exactly as before, it just is not kept in a history.
 */
@RestController
public class CandidateController {

    public record ErrorResponse(String error) {
    }

    public record SignedIn(String token, OffsetDateTime expiresAtUtc, CandidateSummary candidate) {
    }

    public record Registered(CandidateSummary candidate) {
    }

    public record OutcomeResponse(String outcome) {
    }

    private final CandidateAccountService candidates;
    private final CandidateGoogleProperties googleProperties;

    private final PasswordResetService passwordResets;

    public CandidateController(
            CandidateAccountService candidates,
            CandidateGoogleProperties googleProperties,
            PasswordResetService passwordResets) {
        this.googleProperties = googleProperties;
        this.passwordResets = passwordResets;
        this.candidates = candidates;
    }

    @PostMapping("/api/candidates/register")
    public ResponseEntity<?> register(@RequestBody RegisterRequest request) {
        String error = validateEmail(request.email());
        if (error == null) {
            error = validateDisplayName(request.displayName());
        }
        if (error == null) {
            error = validatePassword(request.password());
        }
        if (error != null) {
            return ResponseEntity.badRequest().body(new ErrorResponse(error));
        }

        RegisterResult result = candidates.register(request.email(), request.displayName(), request.password());
        return switch (result.outcome()) {
            case "Registered" -> ResponseEntity
                    .created(URI.create("/api/candidates/me"))
                    .body(new Registered(result.candidate()));
            case "Duplicate" -> ResponseEntity.status(HttpStatus.CONFLICT).body(new ErrorResponse(result.error()));
            default -> ResponseEntity.badRequest().body(new ErrorResponse(result.error()));
        };
    }

    @PostMapping("/api/candidates/auth/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest request) {
        if (isBlank(request.email()) || isBlank(request.password())) {
            return ResponseEntity.badRequest().body(new ErrorResponse("Email and password are required."));
        }

        SignInResult result = candidates.signIn(request.email(), request.password());
        return result.success()
                ? ResponseEntity.ok(new SignedIn(result.token(), result.expiresAtUtc(), result.candidate()))
                : ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ErrorResponse(result.error()));
    }

    /**
     * Google sign-in. The browser sends the id token Google gave it; nothing in
     * it is believed until {@code GoogleIdentityVerifier} has checked the
     * signature and that the audience is this application.
     */
    @PostMapping("/api/candidates/auth/google")
    public ResponseEntity<?> googleLogin(@RequestBody GoogleLoginRequest request) {
        if (request == null || isBlank(request.credential())) {
            return ResponseEntity.badRequest().body(new ErrorResponse("A Google credential is required."));
        }

        SignInResult result = candidates.signInWithGoogle(request.credential());
        return result.success()
                ? ResponseEntity.ok(new SignedIn(result.token(), result.expiresAtUtc(), result.candidate()))
                : ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ErrorResponse(result.error()));
    }

    /**
     * Asks for a reset link.
     *
     * <p>Always accepted, whatever the address. Answering differently for an
     * address that has an account would turn this into a way to find out which
     * addresses are registered.
     */
    @PostMapping("/api/candidates/auth/forgot-password")
    public ResponseEntity<?> forgotPassword(@RequestBody ForgotPasswordRequest request) {
        if (request != null && !isBlank(request.email())) {
            passwordResets.request(request.email());
        }
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/api/candidates/auth/reset-password")
    public ResponseEntity<?> resetPassword(@RequestBody ResetPasswordRequest request) {
        if (request == null || isBlank(request.token()) || isBlank(request.newPassword())) {
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse("A reset link and a new password are both required."));
        }
        if (request.newPassword().length() < 10 || request.newPassword().length() > 128) {
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse("Password must be between 10 and 128 characters."));
        }

        return passwordResets.reset(request.token(), request.newPassword())
                .<ResponseEntity<?>>map(error -> ResponseEntity.badRequest().body(new ErrorResponse(error)))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    /** Which sign-in methods this deployment has configured. */
    @GetMapping("/api/candidates/auth/providers")
    public ResponseEntity<AuthProviders> authProviders() {
        return ResponseEntity.ok(new AuthProviders(
                googleProperties.isEnabled(), googleProperties.getClientId(), passwordResets.isUsable()));
    }

    @GetMapping("/api/candidates/me")
    public ResponseEntity<?> me(Authentication authentication) {
        Optional<UUID> candidateId = currentCandidateId(authentication);
        if (candidateId.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        return candidates.get(candidateId.get())
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).build());
    }

    @PutMapping("/api/candidates/me")
    public ResponseEntity<?> rename(@RequestBody RenameRequest request, Authentication authentication) {
        Optional<UUID> candidateId = currentCandidateId(authentication);
        if (candidateId.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        String error = validateDisplayName(request.displayName());
        if (error != null) {
            return ResponseEntity.badRequest().body(new ErrorResponse(error));
        }

        return candidates.rename(candidateId.get(), request.displayName())
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).build());
    }

    @PutMapping("/api/candidates/me/password")
    public ResponseEntity<?> changePassword(
            @RequestBody ChangePasswordRequest request, Authentication authentication) {
        Optional<UUID> candidateId = currentCandidateId(authentication);
        if (candidateId.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        String error = validatePassword(request.newPassword());
        if (error != null) {
            return ResponseEntity.badRequest().body(new ErrorResponse(error));
        }

        SignInResult result = candidates.changePassword(
                candidateId.get(), request.currentPassword(), request.newPassword());
        // Changing the password signs out everything already holding a token,
        // including the caller, so the client has to sign in again.
        return result.success()
                ? ResponseEntity.ok(new OutcomeResponse("Updated"))
                : ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ErrorResponse(result.error()));
    }

    private static Optional<UUID> currentCandidateId(Authentication authentication) {
        return authentication != null && authentication.getPrincipal() instanceof CandidatePrincipal principal
                ? Optional.of(principal.candidateId())
                : Optional.empty();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String validateEmail(String email) {
        if (isBlank(email)) {
            return "Email is required.";
        }

        String trimmed = email.trim();
        if (trimmed.length() > 256) {
            return "Email must not exceed 256 characters.";
        }
        if (!trimmed.contains("@") || trimmed.startsWith("@") || trimmed.endsWith("@")) {
            return "Email is not a valid address.";
        }
        return null;
    }

    private static String validateDisplayName(String displayName) {
        if (isBlank(displayName)) {
            return "Display name is required.";
        }
        if (displayName.trim().length() > 200) {
            return "Display name must not exceed 200 characters.";
        }
        return null;
    }

    private static String validatePassword(String password) {
        if (isBlank(password)) {
            return "Password is required.";
        }
        if (password.length() < 10 || password.length() > 128) {
            return "Password must be between 10 and 128 characters.";
        }
        return null;
    }
}
