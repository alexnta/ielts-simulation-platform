package com.ielts.api.classroom;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;

/**
 * A class code is a short secret that lets its holder into a room, so guessing
 * at it is throttled like guessing at a password.
 *
 * <p>Six characters from a 32-letter alphabet is a billion codes, which sounds
 * like plenty until you notice the guesser is not after one particular class -
 * any class will do, so the search shortens in proportion to how many exist.
 * Left on the public allowance that is a day or two of guessing against a few
 * hundred classes.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@Testcontainers
@TestPropertySource(properties = {
        "ielts.admin.jwt.secret-key=integration-test-admin-jwt-secret-key-32ch",
        "ielts.candidate.jwt.secret-key=integration-test-candidate-jwt-secret-32ch",
        "ielts.rate-limiting.sign-in-permit-limit=6",
        "ielts.rate-limiting.public-api-permit-limit=1000",
        "spring.data.redis.host=127.0.0.1",
        "spring.data.redis.port=1"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ClassJoinRateLimitTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired
    private TestRestTemplate rest;

    @Test
    @DisplayName("guessing class codes is throttled with 429")
    void guessingClassCodesIsThrottled() {
        // Registering and signing in spend two of the six permits, which is the
        // point: they share a window because they are the same kind of way in.
        String token = registerAndSignIn();

        int refusedOnMerit = 0;
        HttpStatus lastStatus = null;
        // The exact guess that trips it depends on how many permits registering
        // and signing in have already spent, which is not what this pins. What
        // it pins is that guessing stops long before the public allowance would
        // have let it run.
        for (int attempt = 1; attempt <= 10; attempt++) {
            lastStatus = join(token, "ZZZ" + String.format("%03d", attempt));
            if (lastStatus == HttpStatus.TOO_MANY_REQUESTS) {
                break;
            }
            assertThat(lastStatus)
                    .as("guess %d is refused on its merits", attempt)
                    .isEqualTo(HttpStatus.BAD_REQUEST);
            refusedOnMerit++;
        }

        assertThat(lastStatus).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(refusedOnMerit)
                .as("a real student's single code still goes through")
                .isPositive();
    }

    private String registerAndSignIn() {
        String email = "joiner-" + UUID.randomUUID() + "@ielts.test";
        rest.postForEntity("/api/candidates/register", Map.of(
                "email", email, "displayName", "Joiner", "password", "student-password-1"), JsonNode.class);
        ResponseEntity<JsonNode> signedIn = rest.postForEntity("/api/candidates/auth/login",
                Map.of("email", email, "password", "student-password-1"), JsonNode.class);
        assertThat(signedIn.getStatusCode()).isEqualTo(HttpStatus.OK);
        return signedIn.getBody().get("token").stringValue();
    }

    private HttpStatus join(String token, String code) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return (HttpStatus) rest.exchange("/api/classes/join", HttpMethod.POST,
                new HttpEntity<>(Map.of("joinCode", code), headers), JsonNode.class).getStatusCode();
    }
}
