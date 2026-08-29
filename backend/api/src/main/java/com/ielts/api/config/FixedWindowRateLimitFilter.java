package com.ielts.api.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * A fixed one-minute window per caller, replacing the .NET rate limiter, which
 * Spring has no equivalent for. Two policies: a tight one for admin login so
 * password guessing is slow, and a broad one for the rest of the API.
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
     * Caps what a flood of distinct addresses can cost in memory. Reaching it
     * clears the counters, which briefly forgives callers mid-window - the
     * limiter losing a minute of state is a smaller problem than it growing
     * without bound.
     */
    private static final int MAX_TRACKED_CALLERS = 50_000;

    private final RateLimitProperties properties;
    private final Map<String, Window> adminLogin = new ConcurrentHashMap<>();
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

        boolean isAdminLogin = ADMIN_LOGIN_PATH.equals(path) && "POST".equalsIgnoreCase(request.getMethod());
        Map<String, Window> windows = isAdminLogin ? adminLogin : publicApi;
        int limit = isAdminLogin ? properties.getAdminLoginPermitLimit() : properties.getPublicApiPermitLimit();

        if (!windowFor(windows, callerKey(request)).tryAcquire(limit)) {
            response.setStatus(429);
            response.setHeader("Retry-After", "60");
            return;
        }

        chain.doFilter(request, response);
    }

    /**
     * The address to count against. Behind a proxy the socket address is the
     * proxy's, the same for everyone, so the forwarded header has to be read
     * instead - but only where a proxy is known to set it. Trusting it by
     * default would let any caller pick their own bucket and evade the limit
     * entirely, so the header name is configuration, empty unless deployed
     * behind a proxy that overwrites it.
     */
    private String callerKey(HttpServletRequest request) {
        String header = properties.getClientAddressHeader();
        if (header != null && !header.isBlank()) {
            String forwarded = request.getHeader(header);
            if (forwarded != null && !forwarded.isBlank()) {
                // A chain accumulates left to right, so the original client is first.
                int firstSeparator = forwarded.indexOf(',');
                return (firstSeparator < 0 ? forwarded : forwarded.substring(0, firstSeparator)).trim();
            }
        }

        String remote = request.getRemoteAddr();
        return remote != null ? remote : "unknown";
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
