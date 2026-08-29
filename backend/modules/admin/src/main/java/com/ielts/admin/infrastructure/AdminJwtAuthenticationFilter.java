package com.ielts.admin.infrastructure;

import com.ielts.contracts.AdminPrincipal;
import com.ielts.contracts.CandidatePrincipal;
import com.ielts.security.BearerTokenAuthenticationFilter;
import com.ielts.security.BearerTokenService;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Authenticates a staff token. A candidate token never reaches here — it is
 * addressed to another audience — and a token claiming the candidate role is
 * refused outright rather than looked up.
 */
@Component
public class AdminJwtAuthenticationFilter extends BearerTokenAuthenticationFilter {

    private final AdminUserRepository users;

    public AdminJwtAuthenticationFilter(AdminTokenService tokens, AdminUserRepository users) {
        super(tokens);
        this.users = users;
    }

    @Override
    protected Optional<Object> resolvePrincipal(BearerTokenService.TokenClaims claims) {
        if (CandidatePrincipal.ROLE.equals(claims.role())) {
            return Optional.empty();
        }

        UUID userId;
        try {
            userId = UUID.fromString(claims.subject());
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }

        // Checked against the row, so a password change or a deactivation stops
        // tokens already handed out instead of leaving them until they expire.
        if (!users.existsByIdAndActiveTrueAndTokenVersion(userId, claims.tokenVersion())) {
            return Optional.empty();
        }

        return Optional.of(new AdminPrincipal(userId, claims.email(), claims.role()));
    }
}
