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
