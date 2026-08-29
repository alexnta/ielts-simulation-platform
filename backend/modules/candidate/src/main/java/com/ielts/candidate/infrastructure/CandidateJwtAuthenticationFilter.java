package com.ielts.candidate.infrastructure;

import com.ielts.contracts.CandidatePrincipal;
import com.ielts.security.BearerTokenAuthenticationFilter;
import com.ielts.security.BearerTokenService;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class CandidateJwtAuthenticationFilter extends BearerTokenAuthenticationFilter {

    private final CandidateRepository candidates;

    public CandidateJwtAuthenticationFilter(CandidateTokenService tokens, CandidateRepository candidates) {
        super(tokens);
        this.candidates = candidates;
    }

    @Override
    protected Optional<Object> resolvePrincipal(BearerTokenService.TokenClaims claims) {
        if (!CandidatePrincipal.ROLE.equals(claims.role())) {
            return Optional.empty();
        }

        UUID candidateId;
        try {
            candidateId = UUID.fromString(claims.subject());
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }

        // The token version is checked against the row, so a password change or a
        // deactivation takes effect now rather than when the token expires.
        if (!candidates.existsByIdAndActiveTrueAndTokenVersion(candidateId, claims.tokenVersion())) {
            return Optional.empty();
        }

        return candidates.findById(candidateId)
                .map(candidate -> (Object) new CandidatePrincipal(
                        candidate.getId(), candidate.getEmail(), candidate.getDisplayName()));
    }
}
