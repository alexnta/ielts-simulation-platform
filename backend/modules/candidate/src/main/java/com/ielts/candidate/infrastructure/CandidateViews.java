package com.ielts.candidate.infrastructure;

import java.time.OffsetDateTime;
import java.util.UUID;

public final class CandidateViews {

    private CandidateViews() {
    }

    /** What a candidate is told about themselves. No password material, ever. */
    public record CandidateSummary(
            UUID candidateId,
            String email,
            String displayName,
            OffsetDateTime createdAt,
            OffsetDateTime lastLoginAt) {
    }

    public record RegisterRequest(String email, String displayName, String password) {
    }

    public record LoginRequest(String email, String password) {
    }

    public record ForgotPasswordRequest(String email) {
    }

    public record ResetPasswordRequest(String token, String newPassword) {
    }

    /** The id token Google Identity Services hands the browser. */
    public record GoogleLoginRequest(String credential) {
    }

    /**
     * What the SPA needs to decide whether to draw a Google button. The client id
     * is public by design — it identifies the application, it does not authorise
     * anything.
     */
    public record AuthProviders(boolean googleEnabled, String googleClientId, boolean passwordResetEnabled) {
    }

    public record ChangePasswordRequest(String currentPassword, String newPassword) {
    }

    public record RenameRequest(String displayName) {
    }

    public record SignInResult(
            boolean success,
            String token,
            OffsetDateTime expiresAtUtc,
            CandidateSummary candidate,
            String error) {
    }

    public record RegisterResult(String outcome, CandidateSummary candidate, String error) {
    }
}
