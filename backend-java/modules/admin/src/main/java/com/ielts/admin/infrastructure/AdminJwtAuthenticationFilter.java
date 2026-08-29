package com.ielts.admin.infrastructure;

import com.ielts.contracts.AdminPrincipal;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates the admin bearer token, then checks that its subject still maps
 * to an active admin whose token version matches the persisted one. A password
 * change or a deactivation bumps that version, so tokens already handed out stop
 * working immediately instead of lingering until they expire.
 *
 * <p>A missing or unusable token leaves the request anonymous rather than
 * rejecting it here, so endpoints that allow anonymous access still work and the
 * ones that do not answer 401 through the normal authorization path.
 */
@Component
public class AdminJwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";
    private static final long CLOCK_SKEW_SECONDS = 30;

    private final AdminTokenService tokenService;
    private final AdminJwtProperties properties;
    private final AdminUserRepository users;

    public AdminJwtAuthenticationFilter(
            AdminTokenService tokenService,
            AdminJwtProperties properties,
            AdminUserRepository users) {
        this.tokenService = tokenService;
        this.properties = properties;
        this.users = users;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(BEARER_PREFIX)
                && SecurityContextHolder.getContext().getAuthentication() == null) {
            authenticate(request, header.substring(BEARER_PREFIX.length()).trim());
        }

        chain.doFilter(request, response);
    }

    private void authenticate(HttpServletRequest request, String token) {
        if (properties.getSecretKey() == null || properties.getSecretKey().length() < 32) {
            return;
        }

        Claims claims;
        try {
            claims = Jwts.parser()
                    .verifyWith(tokenService.signingKey())
                    .clockSkewSeconds(CLOCK_SKEW_SECONDS)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
        } catch (JwtException | IllegalArgumentException ex) {
            return;
        }

        if (!properties.getIssuer().equals(claims.getIssuer())
                || !claims.getAudience().contains(properties.getAudience())) {
            return;
        }

        UUID userId;
        Integer tokenVersion;
        String role;
        String email;
        try {
            userId = UUID.fromString(claims.getSubject());
            tokenVersion = claims.get("tokenVersion", Integer.class);
            role = claims.get("role", String.class);
            email = claims.get("email", String.class);
        } catch (IllegalArgumentException | NullPointerException ex) {
            return;
        }

        if (tokenVersion == null || role == null) {
            return;
        }

        if (!users.existsByIdAndActiveTrueAndTokenVersion(userId, tokenVersion)) {
            return;
        }

        var authentication = new UsernamePasswordAuthenticationToken(
                new AdminPrincipal(userId, email, role), null, List.of(new SimpleGrantedAuthority(role)));
        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }
}
