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
    private final GoogleIdentityVerifier google;

    public CandidateAccountService(
            CandidateRepository candidates, CandidateTokenService tokens, GoogleIdentityVerifier google) {
        this.google = google;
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

        // The raw address, not the normalised one: the constructor derives the
        // matching key itself and keeps what was typed for display.
        Candidate candidate = new Candidate(
                UUID.randomUUID(), email, displayName, PasswordHasher.hash(password));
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
        // The one moment the plaintext is legitimately in hand is just after it
        // verified, so an account hashed at the old cost is upgraded here rather
        // than left weak until its owner happens to change their password.
        if (PasswordHasher.needsRehash(candidate.getPasswordHash())) {
            candidate.upgradePasswordHash(PasswordHasher.hash(password));
        }
        candidate.recordLogin(OffsetDateTime.now(ZoneOffset.UTC));
        candidates.save(candidate);

        BearerTokenService.IssuedToken issued = tokens.issue(
                candidate.getId().toString(),
                candidate.getEmail(),
                CandidatePrincipal.ROLE,
                candidate.getTokenVersion());
        return new SignInResult(true, issued.token(), issued.expiresAtUtc(), toSummary(candidate), null);
    }

    /**
     * Signs in with a Google id token, creating the account on first use.
     *
     * <p>Matching is by Google's subject first and the verified email only as a
     * fallback, which is what links an account somebody first made with a
     * password to the Google identity for the same address. The other order
     * would be wrong: an email can be given up and reassigned at the provider,
     * and matching on it alone would hand the new holder the old account.
     */
    @Transactional
    public SignInResult signInWithGoogle(String idToken) {
        Optional<GoogleIdentityVerifier.GoogleIdentity> verified = google.verify(idToken);
        if (verified.isEmpty()) {
            return new SignInResult(false, null, null, null, "Google sign-in could not be verified.");
        }

        GoogleIdentityVerifier.GoogleIdentity identity = verified.get();
        String normalizedEmail = Candidate.normalizeEmail(identity.email());

        Candidate candidate = candidates.findByGoogleSubject(identity.subject())
                .or(() -> candidates.findByEmail(normalizedEmail))
                .orElse(null);

        if (candidate == null) {
            // No password: this account has never had one, and password sign-in
            // for it fails on the same branch as a wrong password.
            candidate = new Candidate(UUID.randomUUID(), identity.email(), identity.displayName(), null);
        } else if (!candidate.isActive()) {
            return new SignInResult(false, null, null, null, "Google sign-in could not be verified.");
        }

        candidate.linkGoogle(identity.subject());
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
