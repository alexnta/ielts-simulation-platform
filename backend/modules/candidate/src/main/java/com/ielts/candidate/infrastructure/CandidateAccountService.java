package com.ielts.candidate.infrastructure;

import com.ielts.candidate.domain.Candidate;
import com.ielts.candidate.infrastructure.CandidateViews.CandidateSummary;
import com.ielts.candidate.infrastructure.CandidateViews.RegisterResult;
import com.ielts.candidate.infrastructure.CandidateViews.SignInResult;
import com.ielts.contracts.CandidatePrincipal;
import com.ielts.security.BearerTokenService;
import com.ielts.security.PasswordHasher;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CandidateAccountService {

    private final CandidateRepository candidates;
    private final CandidateTokenService tokens;

    public CandidateAccountService(CandidateRepository candidates, CandidateTokenService tokens) {
        this.candidates = candidates;
        this.tokens = tokens;
    }

    @Transactional
    public RegisterResult register(String email, String displayName, String password) {
        String normalizedEmail = Candidate.normalizeEmail(email);
        if (candidates.existsByEmail(normalizedEmail)) {
            return new RegisterResult("Duplicate", null,
                    "An account with email '" + email.trim() + "' already exists.");
        }

        Candidate candidate = new Candidate(
                UUID.randomUUID(), normalizedEmail, displayName, PasswordHasher.hash(password));
        candidates.save(candidate);
        return new RegisterResult("Registered", toSummary(candidate), null);
    }

    @Transactional
    public SignInResult signIn(String email, String password) {
        Optional<Candidate> found = candidates.findByEmail(Candidate.normalizeEmail(email));
        // One branch for "no such account", "deactivated" and "wrong password", so
        // the response never tells a caller which of the three it was.
        if (found.isEmpty() || !found.get().isActive()
                || !PasswordHasher.verify(found.get().getPasswordHash(), password)) {
            return new SignInResult(false, null, null, null, "Invalid email or password.");
        }

        Candidate candidate = found.get();
        candidate.recordLogin(OffsetDateTime.now(ZoneOffset.UTC));
        candidates.save(candidate);

        BearerTokenService.IssuedToken issued = tokens.issue(
                candidate.getId().toString(),
                candidate.getEmail(),
                CandidatePrincipal.ROLE,
                candidate.getTokenVersion());
        return new SignInResult(true, issued.token(), issued.expiresAtUtc(), toSummary(candidate), null);
    }

    @Transactional(readOnly = true)
    public Optional<CandidateSummary> get(UUID candidateId) {
        return candidates.findById(candidateId).map(CandidateAccountService::toSummary);
    }

    @Transactional
    public SignInResult changePassword(UUID candidateId, String currentPassword, String newPassword) {
        Optional<Candidate> found = candidates.findById(candidateId);
        if (found.isEmpty() || !found.get().isActive()
                || !PasswordHasher.verify(found.get().getPasswordHash(), currentPassword)) {
            return new SignInResult(false, null, null, null, "Invalid email or password.");
        }

        Candidate candidate = found.get();
        candidate.changePassword(PasswordHasher.hash(newPassword));
        candidates.save(candidate);
        return new SignInResult(true, null, null, toSummary(candidate), null);
    }

    @Transactional
    public Optional<CandidateSummary> rename(UUID candidateId, String displayName) {
        return candidates.findById(candidateId).map(candidate -> {
            candidate.rename(displayName);
            candidates.save(candidate);
            return toSummary(candidate);
        });
    }

    private static CandidateSummary toSummary(Candidate candidate) {
        return new CandidateSummary(
                candidate.getId(),
                candidate.getEmail(),
                candidate.getDisplayName(),
                candidate.getCreatedAt(),
                candidate.getLastLoginAt());
    }
}
