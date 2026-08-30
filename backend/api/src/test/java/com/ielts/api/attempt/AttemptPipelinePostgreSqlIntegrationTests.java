package com.ielts.api.attempt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;

/**
 * The whole sitting, end to end: an attempt is created from published content,
 * answered, submitted, graded by Scoring off the outbox, and turned into a report.
 * Nothing here is stubbed — the point is that the events actually flow.
 *
 * <p>Redis is deliberately pointed nowhere, so this also covers the fallback the
 * platform depends on when the write-behind buffer is unavailable: answers go
 * straight to PostgreSQL and nothing is lost.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@Testcontainers
@TestPropertySource(properties = {
        "ielts.admin.jwt.secret-key=integration-test-admin-jwt-secret-key-32ch",
        "ielts.rate-limiting.public-api-permit-limit=10000",
        "spring.data.redis.host=127.0.0.1",
        "spring.data.redis.port=1"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class AttemptPipelinePostgreSqlIntegrationTests {

    /** The seeded practice exam every fresh database starts with. */
    private static final UUID EXAM_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID VERSION_ID = UUID.fromString("20000000-0000-0000-0000-000000000003");

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired
    private TestRestTemplate rest;

    /** Used only to move a deadline into the past; there is no API for time travel. */
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("carries a sitting from answer to score report")
    void carriesASittingFromAnswerToScoreReport() {
        JsonNode attempt = startedAttempt("Reading");
        UUID attemptId = UUID.fromString(attempt.get("attemptId").stringValue());
        List<JsonNode> questions = questionsOf(attempt);

        JsonNode saved = post("/api/attempts/" + attemptId + "/answers/batch", Map.of(
                "clientInstanceId", "pipeline-client",
                "sequence", 1,
                "answerMutations", List.of(Map.of(
                        "questionId", questions.get(0).get("id").stringValue(),
                        "value", "False")),
                "reviewMutations", List.of()));
        assertThat(saved.get("outcome").stringValue()).isEqualTo("Accepted");
        // With no buffer available the answer is committed straight away.
        assertThat(saved.get("durableState").stringValue()).isEqualTo("Persisted");

        JsonNode submitted = post("/api/attempts/" + attemptId + "/submit",
                Map.of("idempotencyKey", "pipeline-key"));
        assertThat(submitted.get("outcome").stringValue()).isEqualTo("Submitted");

        JsonNode report = awaitReport(attemptId);
        assertThat(report.get("correctCount").asInt()).isEqualTo(1);
        assertThat(report.get("answeredCount").asInt()).isEqualTo(1);
        assertThat(report.get("objectiveQuestionCount").asInt()).isEqualTo(4);
        assertThat(report.get("isBandProvisional").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("publishes the server clock the countdown is measured against")
    void publishesTheServerClock() {
        ResponseEntity<JsonNode> response = rest.getForEntity("/api/time", JsonNode.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        OffsetDateTime serverNow = OffsetDateTime.parse(response.getBody().get("serverNowUtc").stringValue());
        // A candidate's browser corrects its countdown against this, so it has to
        // be the real UTC clock rather than whatever zone the host happens to run in.
        assertThat(serverNow).isCloseTo(
                OffsetDateTime.now(ZoneOffset.UTC), within(2, java.time.temporal.ChronoUnit.MINUTES));
    }

    @Test
    @DisplayName("marks a paper whose time ran out, with nobody there to press submit")
    void marksAPaperWhoseTimeRanOut() {
        JsonNode attempt = startedAttempt("Reading");
        UUID attemptId = UUID.fromString(attempt.get("attemptId").stringValue());
        List<JsonNode> questions = questionsOf(attempt);

        post("/api/attempts/" + attemptId + "/answers/batch", Map.of(
                "clientInstanceId", "ran-out-client",
                "sequence", 1,
                "answerMutations", List.of(Map.of(
                        "questionId", questions.get(0).get("id").stringValue(),
                        "value", "False")),
                "reviewMutations", List.of()));

        // The clock runs out with nobody watching: the candidate closed the tab, or
        // simply sat there as it hit zero. Nothing else happens from the client.
        jdbc.update(
                "UPDATE attempt.attempts SET target_end_at_utc = now() - interval '1 minute' WHERE id = ?",
                attemptId);

        // Their answers are still marked, because the deadline is the server's to act on.
        JsonNode report = awaitReport(attemptId);
        assertThat(report.get("correctCount").asInt()).isEqualTo(1);
        assertThat(report.get("answeredCount").asInt()).isEqualTo(1);
        assertThat(report.get("objectiveQuestionCount").asInt()).isEqualTo(4);

        JsonNode reloaded = rest.getForEntity("/api/attempts/" + attemptId, JsonNode.class).getBody();
        assertThat(reloaded.get("status").stringValue()).isEqualTo("Expired");
    }

    @Test
    @DisplayName("leaves a paper the candidate submitted exactly as they submitted it")
    void leavesASubmittedPaperAlone() {
        JsonNode attempt = startedAttempt("Reading");
        UUID attemptId = UUID.fromString(attempt.get("attemptId").stringValue());

        post("/api/attempts/" + attemptId + "/submit", Map.of("idempotencyKey", "before-the-sweep"));
        // The deadline passes afterwards; the sweep must not touch a finished paper.
        jdbc.update(
                "UPDATE attempt.attempts SET target_end_at_utc = now() - interval '1 minute' WHERE id = ?",
                attemptId);
        awaitReport(attemptId);

        Awaitility.await().during(Duration.ofSeconds(3)).atMost(Duration.ofSeconds(6)).until(() ->
                "Submitted".equals(rest.getForEntity("/api/attempts/" + attemptId, JsonNode.class)
                        .getBody().get("status").stringValue()));
    }

    @Test
    @DisplayName("accepts one of several identical batches and calls the rest duplicates")
    void acceptsOneOfSeveralIdenticalBatches() throws Exception {
        JsonNode attempt = startedAttempt("Reading");
        UUID attemptId = UUID.fromString(attempt.get("attemptId").stringValue());
        String questionId = questionsOf(attempt).get(0).get("id").stringValue();

        Map<String, Object> payload = Map.of(
                "clientInstanceId", "race-client",
                "sequence", 7,
                "answerMutations", List.of(Map.of("questionId", questionId, "value", "Not Given")),
                "reviewMutations", List.of());

        List<String> outcomes = inParallel(4, () ->
                post("/api/attempts/" + attemptId + "/answers/batch", payload).get("outcome").stringValue());

        assertThat(outcomes).filteredOn("Accepted"::equals).hasSize(1);
        assertThat(outcomes).filteredOn("Duplicate"::equals).hasSize(3);
    }

    @Test
    @DisplayName("submits exactly once when several submits race with the same key")
    void submitsExactlyOnceUnderARace() throws Exception {
        JsonNode attempt = startedAttempt("Reading");
        UUID attemptId = UUID.fromString(attempt.get("attemptId").stringValue());

        List<String> outcomes = inParallel(4, () ->
                post("/api/attempts/" + attemptId + "/submit", Map.of("idempotencyKey", "race-key"))
                        .get("outcome").stringValue());

        assertThat(outcomes).filteredOn("Submitted"::equals).hasSize(1);
        assertThat(outcomes).filteredOn("Duplicate"::equals).hasSize(3);
    }

    @Test
    @DisplayName("refuses an answer that arrives after the attempt was submitted")
    void refusesAnAnswerAfterSubmit() {
        JsonNode attempt = startedAttempt("Reading");
        UUID attemptId = UUID.fromString(attempt.get("attemptId").stringValue());
        String questionId = questionsOf(attempt).get(0).get("id").stringValue();

        post("/api/attempts/" + attemptId + "/submit", Map.of("idempotencyKey", "late-key"));

        ResponseEntity<JsonNode> late = rest.postForEntity(
                "/api/attempts/" + attemptId + "/answers/batch",
                Map.of("clientInstanceId", "late-client", "sequence", 9,
                        "answerMutations", List.of(Map.of("questionId", questionId, "value", "True")),
                        "reviewMutations", List.of()),
                JsonNode.class);

        assertThat(late.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(late.getBody().get("outcome").stringValue()).isEqualTo("Rejected");
    }

    @Test
    @DisplayName("refuses an answer to a question outside the attempt's own section")
    void refusesAnAnswerFromAnotherSection() {
        JsonNode attempt = startedAttempt("Reading");
        UUID attemptId = UUID.fromString(attempt.get("attemptId").stringValue());
        UUID foreign = UUID.randomUUID();

        ResponseEntity<JsonNode> response = rest.postForEntity(
                "/api/attempts/" + attemptId + "/answers/batch",
                Map.of("clientInstanceId", "c", "sequence", 1,
                        "answerMutations", List.of(Map.of("questionId", foreign.toString(), "value", "True")),
                        "reviewMutations", List.of()),
                JsonNode.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().get("error").stringValue())
                .isEqualTo("Question " + foreign + " is not part of the attempt section.");
    }

    private JsonNode startedAttempt(String sectionType) {
        JsonNode created = post("/api/attempts", Map.of(
                "examId", EXAM_ID.toString(),
                "examVersionId", VERSION_ID.toString(),
                "candidateName", "Pipeline",
                "sectionType", sectionType));
        return post("/api/attempts/" + created.get("attemptId").stringValue() + "/start", Map.of());
    }

    /**
     * The snapshot carries the whole exam, but an attempt may only answer its own
     * section — answering another one is exactly what the API rejects.
     */
    private static List<JsonNode> questionsOf(JsonNode attempt) {
        String sectionType = attempt.get("sectionType").stringValue();
        List<JsonNode> questions = new ArrayList<>();
        attempt.get("snapshot").get("sections").forEach(section -> {
            if (!section.get("type").stringValue().equals(sectionType)) {
                return;
            }
            section.get("parts").forEach(part ->
                    part.get("questionGroups").forEach(group ->
                            group.get("questions").forEach(questions::add)));
        });
        return questions;
    }

    private JsonNode awaitReport(UUID attemptId) {
        Awaitility.await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(200)).until(() ->
                rest.getForEntity("/api/reports/attempts/" + attemptId, JsonNode.class)
                        .getStatusCode() == HttpStatus.OK);
        return rest.getForEntity("/api/reports/attempts/" + attemptId, JsonNode.class).getBody();
    }

    private JsonNode post(String path, Object body) {
        return rest.postForEntity(path, body, JsonNode.class).getBody();
    }

    private static <T> List<T> inParallel(int count, Callable<T> action) throws Exception {
        try (ExecutorService pool = Executors.newFixedThreadPool(count)) {
            List<Future<T>> futures = new ArrayList<>();
            for (int index = 0; index < count; index++) {
                futures.add(pool.submit(action));
            }

            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get());
            }
            return results;
        }
    }
}
