package com.ielts.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * The limiter counts per caller, so the thing worth pinning is that one caller's
 * traffic cannot deny another's - a class sits at once, and a process-wide
 * window could not tell their autosaves apart from an attack.
 */
class FixedWindowRateLimitFilterTests {

    private static FixedWindowRateLimitFilter filter(int publicApi, int adminLogin, String clientHeader) {
        RateLimitProperties properties = new RateLimitProperties();
        properties.setPublicApiPermitLimit(publicApi);
        properties.setAdminLoginPermitLimit(adminLogin);
        properties.setClientAddressHeader(clientHeader);
        return new FixedWindowRateLimitFilter(properties);
    }

    private static MockHttpServletRequest get(String path, String remoteAddress) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.setRemoteAddr(remoteAddress);
        return request;
    }

    private static int statusOf(FixedWindowRateLimitFilter filter, HttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response.getStatus();
    }

    @Test
    @DisplayName("one caller running out of permits does not refuse another caller")
    void countsEachCallerSeparately() throws Exception {
        FixedWindowRateLimitFilter filter = filter(2, 10, "");

        assertThat(statusOf(filter, get("/api/catalog/exams", "10.0.0.1"))).isEqualTo(200);
        assertThat(statusOf(filter, get("/api/catalog/exams", "10.0.0.1"))).isEqualTo(200);
        assertThat(statusOf(filter, get("/api/catalog/exams", "10.0.0.1")))
                .as("the third request from this caller is over its limit")
                .isEqualTo(429);

        assertThat(statusOf(filter, get("/api/catalog/exams", "10.0.0.2")))
                .as("a second caller has its own window, which the first cannot exhaust")
                .isEqualTo(200);
    }

    @Test
    @DisplayName("the forwarded header is ignored unless a proxy is configured to set it")
    void ignoresAnUntrustedForwardedHeader() throws Exception {
        FixedWindowRateLimitFilter filter = filter(2, 10, "");

        for (int attempt = 1; attempt <= 2; attempt++) {
            MockHttpServletRequest request = get("/api/catalog/exams", "10.0.0.1");
            request.addHeader("X-Forwarded-For", "1.2.3." + attempt);
            assertThat(statusOf(filter, request)).isEqualTo(200);
        }

        MockHttpServletRequest spoofed = get("/api/catalog/exams", "10.0.0.1");
        spoofed.addHeader("X-Forwarded-For", "1.2.3.99");
        assertThat(statusOf(filter, spoofed))
                .as("a caller cannot pick a fresh bucket by inventing a header")
                .isEqualTo(429);
    }

    @Test
    @DisplayName("behind a proxy, the client from the forwarded chain is what gets counted")
    void countsTheForwardedClientWhenConfigured() throws Exception {
        FixedWindowRateLimitFilter filter = filter(1, 10, "X-Forwarded-For");

        MockHttpServletRequest first = get("/api/catalog/exams", "172.16.0.1");
        first.addHeader("X-Forwarded-For", "203.0.113.5, 172.16.0.1");
        assertThat(statusOf(filter, first)).isEqualTo(200);

        MockHttpServletRequest same = get("/api/catalog/exams", "172.16.0.1");
        same.addHeader("X-Forwarded-For", "203.0.113.5, 172.16.0.1");
        assertThat(statusOf(filter, same)).isEqualTo(429);

        MockHttpServletRequest other = get("/api/catalog/exams", "172.16.0.1");
        other.addHeader("X-Forwarded-For", "203.0.113.6, 172.16.0.1");
        assertThat(statusOf(filter, other))
                .as("behind one proxy every candidate shares a socket address, so only the chain separates them")
                .isEqualTo(200);
    }

    @Test
    @DisplayName("the tight login limit is counted apart from the rest of the API")
    void keepsLoginAndPublicApiApart() throws Exception {
        FixedWindowRateLimitFilter filter = filter(10, 1, "");

        MockHttpServletRequest login = new MockHttpServletRequest("POST", "/api/admin/auth/login");
        login.setRemoteAddr("10.0.0.1");
        assertThat(statusOf(filter, login)).isEqualTo(200);

        MockHttpServletRequest again = new MockHttpServletRequest("POST", "/api/admin/auth/login");
        again.setRemoteAddr("10.0.0.1");
        assertThat(statusOf(filter, again)).isEqualTo(429);

        assertThat(statusOf(filter, get("/api/catalog/exams", "10.0.0.1")))
                .as("using up the login permits does not lock the same caller out of the exam")
                .isEqualTo(200);
    }

    @Test
    @DisplayName("anything outside /api is not counted at all")
    void leavesNonApiRequestsAlone() throws Exception {
        FixedWindowRateLimitFilter filter = filter(1, 1, "");

        assertThat(statusOf(filter, get("/index.html", "10.0.0.1"))).isEqualTo(200);
        assertThat(statusOf(filter, get("/media/cam16/t1p1.mp3", "10.0.0.1"))).isEqualTo(200);
    }
}
