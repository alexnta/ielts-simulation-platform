package com.ielts.api.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * A fixed one-minute window per policy, replacing the .NET rate limiter, which
 * Spring has no equivalent for. Two policies, matching the .NET host: a tighter
 * one for admin login so password guessing is slow, and a broader one for the
 * rest of the API.
 *
 * <p>Like the .NET limiter this replaces, the window is process-wide rather than
 * per caller, and there is no queue: over the limit is refused at once with 429.
 * Running more than one instance therefore multiplies the effective limit.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class FixedWindowRateLimitFilter extends OncePerRequestFilter {

    private static final Duration WINDOW = Duration.ofMinutes(1);
    private static final String ADMIN_LOGIN_PATH = "/api/admin/auth/login";

    private final RateLimitProperties properties;
    private final Window adminLogin = new Window();
    private final Window publicApi = new Window();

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
        Window window = isAdminLogin ? adminLogin : publicApi;
        int limit = isAdminLogin ? properties.getAdminLoginPermitLimit() : properties.getPublicApiPermitLimit();

        if (!window.tryAcquire(limit)) {
            response.setStatus(429);
            return;
        }

        chain.doFilter(request, response);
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
