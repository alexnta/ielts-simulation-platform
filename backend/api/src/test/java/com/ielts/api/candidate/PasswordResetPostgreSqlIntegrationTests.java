package com.ielts.api.candidate;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;

/**
 * The forgotten-password flow, run end to end against a mail sender that keeps
 * the message instead of sending it.
 *
 * <p>The negative cases live with the rest of the candidate account tests. What
 * needs a configured mailbox is the part that actually works: that the link in
 * the email opens the account exactly once, that using it signs every existing
 * session out, and that asking for a second link retires the first — a message
 * sent to an address the candidate has since lost must not stay usable.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
        "ielts.admin.jwt.secret-key=integration-test-admin-jwt-secret-key-32ch",
        "ielts.candidate.jwt.secret-key=integration-test-candidate-jwt-secret-32ch",
        "ielts.candidate.password-reset.enabled=true",
        "ielts.candidate.password-reset.site-url=https://ielts.test/",
        "ielts.candidate.password-reset.from-address=no-reply@ielts.test",
        "ielts.rate-limiting.public-api-permit-limit=10000",
        "ielts.rate-limiting.sign-in-permit-limit=1000",
        "spring.data.redis.host=127.0.0.1",
        "spring.data.redis.port=1"
})
class PasswordResetPostgreSqlIntegrationTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private RecordingMailSender mail;

    @Test
    @DisplayName("the emailed link sets a new password, once, and signs out what was already open")
    void resetsThePasswordAndSignsOutOldSessions() {
        String email = unique("reset");
        register(email, "Reset Candidate", "candidate-password-1");
        String oldSession = signIn(email, "candidate-password-1");
        assertThat(meStatus(oldSession)).isEqualTo(HttpStatus.OK);

        mail.clear();
        forgotPassword(email);

        // Addressed to the candidate as they typed it, not to the upper-cased
        // matching key.
        assertThat(mail.sent()).hasSize(1);
        assertThat(mail.sent().getFirst().getTo()).containsExactly(email);
        String token = tokenFromLastEmail();

        // Asking for a link changes nothing on its own.
        assertThat(meStatus(oldSession)).isEqualTo(HttpStatus.OK);

        assertThat(reset(token, "candidate-password-2").getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        // The old password is gone, the new one works.
        assertThat(loginStatus(email, "candidate-password-1")).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(signIn(email, "candidate-password-2")).isNotBlank();

        // Whoever knew the old password is locked out, including this browser.
        assertThat(meStatus(oldSession)).isEqualTo(HttpStatus.UNAUTHORIZED);

        // The link is spent.
        ResponseEntity<JsonNode> replay = reset(token, "candidate-password-3");
        assertThat(replay.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(replay.getBody().get("error").stringValue()).isEqualTo("That reset link is no longer valid.");
        assertThat(loginStatus(email, "candidate-password-3")).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("asking for a second link retires the first")
    void asecondRequestRetiresTheFirstLink() {
        String email = unique("second-link");
        register(email, "Second Link", "candidate-password-1");

        mail.clear();
        forgotPassword(email);
        String first = tokenFromLastEmail();

        forgotPassword(email);
        String second = tokenFromLastEmail();
        assertThat(second).isNotEqualTo(first);

        assertThat(reset(first, "candidate-password-2").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(reset(second, "candidate-password-2").getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    }

    @Test
    @DisplayName("an address with no account is answered the same way, and sends nothing")
    void unknownAddressIsIndistinguishable() {
        String known = unique("known");
        register(known, "Known", "candidate-password-1");

        mail.clear();
        ResponseEntity<Void> forKnown = forgotPassword(known);
        int sentForKnown = mail.sent().size();

        mail.clear();
        ResponseEntity<Void> forUnknown = forgotPassword(unique("nobody"));

        assertThat(forUnknown.getStatusCode()).isEqualTo(forKnown.getStatusCode());
        assertThat(sentForKnown).isEqualTo(1);
        assertThat(mail.sent()).isEmpty();
    }

    @Test
    @DisplayName("the SPA is told the flow is available")
    void reportsPasswordResetOn() {
        JsonNode providers = rest.getForObject("/api/candidates/auth/providers", JsonNode.class);
        assertThat(providers.get("passwordResetEnabled").booleanValue()).isTrue();
    }

    private String tokenFromLastEmail() {
        assertThat(mail.sent()).isNotEmpty();
        String body = mail.sent().getLast().getText();
        int at = body.indexOf("?token=");
        assertThat(at).isNotEqualTo(-1);
        String rest = body.substring(at + "?token=".length());
        int end = rest.indexOf('\n');
        return (end == -1 ? rest : rest.substring(0, end)).trim();
    }

    private ResponseEntity<JsonNode> register(String email, String displayName, String password) {
        return rest.postForEntity("/api/candidates/register",
                Map.of("email", email, "displayName", displayName, "password", password), JsonNode.class);
    }

    private ResponseEntity<Void> forgotPassword(String email) {
        return rest.postForEntity("/api/candidates/auth/forgot-password", Map.of("email", email), Void.class);
    }

    private ResponseEntity<JsonNode> reset(String token, String newPassword) {
        return rest.postForEntity("/api/candidates/auth/reset-password",
                Map.of("token", token, "newPassword", newPassword), JsonNode.class);
    }

    private String signIn(String email, String password) {
        ResponseEntity<JsonNode> response = rest.postForEntity("/api/candidates/auth/login",
                Map.of("email", email, "password", password), JsonNode.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody().get("token").stringValue();
    }

    private HttpStatus loginStatus(String email, String password) {
        return (HttpStatus) rest.postForEntity("/api/candidates/auth/login",
                Map.of("email", email, "password", password), JsonNode.class).getStatusCode();
    }

    private HttpStatus meStatus(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return (HttpStatus) rest.exchange("/api/candidates/me", HttpMethod.GET,
                new HttpEntity<>(headers), JsonNode.class).getStatusCode();
    }

    private static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID() + "@ielts.test";
    }

    @TestConfiguration
    static class MailConfiguration {

        @Bean
        RecordingMailSender recordingMailSender() {
            return new RecordingMailSender();
        }
    }

    /**
     * Extends the real sender rather than mocking the interface, so the service
     * under test is wired to exactly the type it would be in production. Nothing
     * leaves the process: the only method the flow calls is overridden.
     */
    static class RecordingMailSender extends JavaMailSenderImpl implements JavaMailSender {

        private final List<SimpleMailMessage> sent = new CopyOnWriteArrayList<>();

        @Override
        public void send(SimpleMailMessage... messages) {
            sent.addAll(List.of(messages));
        }

        List<SimpleMailMessage> sent() {
            return sent;
        }

        void clear() {
            sent.clear();
        }
    }
}
