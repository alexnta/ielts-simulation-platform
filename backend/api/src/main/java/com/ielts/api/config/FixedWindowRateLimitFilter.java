package com.ielts.api.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * A fixed one-minute window per caller, replacing the .NET rate limiter, which
 * Spring has no equivalent for. Three policies: a tight one for staff login, a
 * tight one for candidate sign-in and registration, and a broad one for the rest
 * of the API. Anything with a password behind it is counted apart from ordinary
 * traffic, because the public limit is sized for a class autosaving and would let
 * a script try a password more than a thousand times a minute.
 *
 * <p>Counting per caller rather than per process is what makes this usable by a
 * class at once. A process-wide window cannot tell one candidate's autosaves
 * from an attack, so a single busy sitting would refuse everyone else's answers.
 *
 * <p>A NATed classroom shares one address, so the public limit has to cover a
 * whole room rather than one person; it is there to stop a script, not to pace
 * candidates. There is no queue: over the limit is refused at once with 429.
 * Running more than one instance multiplies the effective limit, as before.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class FixedWindowRateLimitFilter extends OncePerRequestFilter {

    private static final Duration WINDOW = Duration.ofMinutes(1);
    private static final String ADMIN_LOGIN_PATH = "/api/admin/auth/login";
    /**
     * Every way in for a candidate: guessing a password and farming addresses both count here.
     *
     * <p>Joining a class is one of them. The code is six characters from a
     * 32-letter alphabet, which is a billion codes and sounds like enough - but
     * the guesser is not looking for one code, they are looking for any class,
     * so the search shortens in proportion to how many exist. Under the public
     * allowance a deployment with a few hundred classes is a day or two of
     * sustained guessing; under this one it is months. A student types their
     * code once, so nothing legitimate notices the difference.
     */
    private static final Set<String> CANDIDATE_SIGN_IN_PATHS =
            Set.of("/api/candidates/auth/login", "/api/candidates/auth/google",
                    "/api/candidates/auth/forgot-password", "/api/candidates/auth/reset-password",
                    "/api/candidates/register", "/api/classes/join",
                    "/api/workspace/invitations/preview", "/api/workspace/invitations/accept");

    /**
     * Caps what a flood of distinct addresses can cost in memory. Reaching it
     * clears the counters, which briefly forgives callers mid-window - the
     * limiter losing a minute of state is a smaller problem than it growing
     * without bound.
     */
    private static final int MAX_TRACKED_CALLERS = 50_000;

    private final RateLimitProperties properties;
    private final Map<String, Window> adminLogin = new ConcurrentHashMap<>();
    private final Map<String, Window> signIn = new ConcurrentHashMap<>();
    private final Map<String, Window> publicApi = new ConcurrentHashMap<>();

    public FixedWindowRateLimitFilter(RateLimitProperties properties) {
        this.properties = properties;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        if (!path.startsWith("/api/")) {
            chain.doFilter(request, response);
            return;
        }

        Policy policy = policyFor(request, path);
        if (!windowFor(policy.windows(), callerKey(request)).tryAcquire(policy.limit())) {
            response.setStatus(429);
            response.setHeader("Retry-After", "60");
            return;
        }

        chain.doFilter(request, response);
    }

    /** Which counter a request belongs in, and how many it is allowed. */
    private record Policy(Map<String, Window> windows, int limit) {
    }

    private Policy policyFor(HttpServletRequest request, String path) {
        if ("POST".equalsIgnoreCase(request.getMethod())) {
            if (ADMIN_LOGIN_PATH.equals(path)) {
                return new Policy(adminLogin, properties.getAdminLoginPermitLimit());
            }
            if (CANDIDATE_SIGN_IN_PATHS.contains(path)) {
                return new Policy(signIn, properties.getSignInPermitLimit());
            }
        }
        return new Policy(publicApi, properties.getPublicApiPermitLimit());
    }

    /**
     * The address to count against. Behind a proxy the socket address is the
     * proxy's, the same for everyone, so the forwarded header has to be read
     * instead - but only where a proxy is known to set it. Trusting it by
     * default would let any caller pick their own bucket and evade the limit
     * entirely, so the header name is configuration, empty unless deployed
     * behind a proxy.
     *
     * <p>Read from the right, one entry per proxy, rather than from the left. In
     * the deployment as it stands the two readings agree: Caddy discards a
     * caller-supplied chain and writes what it observed, so the API is handed
     * {@code <client>, <caddy>} and the leftmost entry is already the client.
     * That was verified against the real containers rather than assumed - but it
     * is a property of Caddy's defaults, not of this code, and the two readings
     * fail differently when it stops holding. Reading from the left would then
     * silently count a bucket the caller named, and the limit would be gone with
     * nothing to show for it. Reading from the right lands everyone in one
     * bucket instead, which refuses traffic loudly and gets noticed.
     */
    private String callerKey(HttpServletRequest request) {
        String header = properties.getClientAddressHeader();
        if (header != null && !header.isBlank()) {
            String forwarded = request.getHeader(header);
            if (forwarded != null && !forwarded.isBlank()) {
                String[] chain = forwarded.split(",");
                int index = chain.length - 1 - Math.max(0, properties.getTrustedProxyHops());
                if (index >= 0) {
                    String candidate = chain[index].trim();
                    // A chain entry may legitimately be an obscured token rather than
                    // an address; anything that is not an address is not a bucket.
                    if (isAddressLike(candidate)) {
                        return candidate;
                    }
                }
            }
        }

        String remote = request.getRemoteAddr();
        return remote != null ? remote : "unknown";
    }

    /** IPv4, IPv6, and the bracketed or zone-suffixed forms a proxy may write. */
    private static boolean isAddressLike(String value) {
        if (value.isEmpty() || value.length() > 64) {
            return false;
        }

        boolean hasDigitOrColon = false;
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            boolean allowed = (character >= '0' && character <= '9')
                    || (character >= 'a' && character <= 'f')
                    || (character >= 'A' && character <= 'F')
                    || character == '.' || character == ':' || character == '%'
                    || character == '[' || character == ']';
            if (!allowed) {
                return false;
            }
            hasDigitOrColon |= (character >= '0' && character <= '9') || character == ':';
        }
        return hasDigitOrColon;
    }

    private static Window windowFor(Map<String, Window> windows, String key) {
        Window existing = windows.get(key);
        if (existing != null) {
            return existing;
        }

        if (windows.size() >= MAX_TRACKED_CALLERS) {
            windows.clear();
        }

        return windows.computeIfAbsent(key, ignored -> new Window());
    }

    /** Counts permits in the current window and rolls over when it elapses. */
    private static final class Window {

        private final AtomicLong startedAtNanos = new AtomicLong(System.nanoTime());
        private final AtomicLong permitsUsed = new AtomicLong();

        boolean tryAcquire(int limit) {
            long now = System.nanoTime();
            long startedAt = startedAtNanos.get();
            if (now - startedAt >= WINDOW.toNanos() && startedAtNanos.compareAndSet(startedAt, now)) {
                permitsUsed.set(0);
            }

            return permitsUsed.incrementAndGet() <= limit;
        }
    }
}
