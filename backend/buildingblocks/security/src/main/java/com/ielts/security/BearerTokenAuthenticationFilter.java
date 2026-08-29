package com.ielts.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates a bearer token for one module's audience.
 *
 * <p>Two things happen here that a signature check alone does not give. The
 * token's version is compared against the account's, so a password change or a
 * deactivation stops tokens already handed out rather than leaving them valid
 * until they expire. And a token addressed to another audience is ignored
 * rather than rejected, so a candidate token cannot be presented as staff and
 * the filter for its own audience still gets a turn.
 *
 * <p>A missing or unusable token leaves the request anonymous rather than
 * failing here, so endpoints that allow anonymous access still work and the
 * ones that do not answer through the normal authorisation path.
 */
public abstract class BearerTokenAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final BearerTokenService tokens;

    protected BearerTokenAuthenticationFilter(BearerTokenService tokens) {
        this.tokens = tokens;
    }

    /**
     * Whether the account named by the token still exists, is active, and is on
     * this token version. Returns the principal to authenticate as, or empty to
     * leave the request anonymous.
     */
    protected abstract Optional<Object> resolvePrincipal(BearerTokenService.TokenClaims claims);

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
        Optional<BearerTokenService.TokenClaims> claims = tokens.read(token);
        if (claims.isEmpty()) {
            return;
        }

        Optional<Object> principal = resolvePrincipal(claims.get());
        if (principal.isEmpty()) {
            return;
        }

        var authentication = new UsernamePasswordAuthenticationToken(
                principal.get(), null, List.of(new SimpleGrantedAuthority(claims.get().role())));
        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }
}
