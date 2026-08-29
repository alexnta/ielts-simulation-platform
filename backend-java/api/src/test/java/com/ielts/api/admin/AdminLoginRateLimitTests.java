package com.ielts.api.admin;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpStatus;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;

/**
 * The login limiter is what makes password guessing slow, so it gets a test of
 * its own rather than being something the other tests merely trip over.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@Testcontainers
@TestPropertySource(properties = {
        "ielts.admin.jwt.secret-key=integration-test-admin-jwt-secret-key-32ch",
        "ielts.rate-limiting.admin-login-permit-limit=3",
        "ielts.rate-limiting.public-api-permit-limit=1000"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class AdminLoginRateLimitTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired
    private TestRestTemplate rest;

    @Test
    @DisplayName("refuses login attempts past the permit limit with 429")
    void refusesLoginAttemptsPastTheLimit() {
        Map<String, String> credentials = Map.of("email", "nobody@ielts.test", "password", "wrong-password-1");

        for (int attempt = 1; attempt <= 3; attempt++) {
            assertThat(rest.postForEntity("/api/admin/auth/login", credentials, JsonNode.class).getStatusCode())
                    .as("attempt %d is within the limit", attempt)
                    .isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        assertThat(rest.postForEntity("/api/admin/auth/login", credentials, JsonNode.class).getStatusCode())
                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    }

    @Test
    @DisplayName("the tighter login limit does not apply to the rest of the API")
    void loginLimitDoesNotApplyElsewhere() {
        for (int attempt = 1; attempt <= 10; attempt++) {
            assertThat(rest.getForEntity("/api/status", JsonNode.class).getStatusCode()).isEqualTo(HttpStatus.OK);
        }
    }
}
