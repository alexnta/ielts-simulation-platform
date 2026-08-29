package com.ielts.api.scoring;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.awaitility.Awaitility;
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
 * Writing is never scored automatically, so a submitted essay is only ever worth
 * a band once a person has given it one. These pin the rules a marker works
 * under, and the point at which the candidate is allowed to see the result.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@Testcontainers
@TestPropertySource(properties = {
        "ielts.admin.jwt.secret-key=integration-test-admin-jwt-secret-key-32ch",
        "ielts.admin.seed.email=marker@ielts.test",
        "ielts.admin.seed.password=seed-marker-password",
        "ielts.rate-limiting.public-api-permit-limit=10000",
        "ielts.rate-limiting.admin-login-permit-limit=1000",
        "spring.data.redis.host=127.0.0.1",
        "spring.data.redis.port=1"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class WritingMarkingPostgreSqlIntegrationTests {

    private static final UUID EXAM_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID VERSION_ID = UUID.fromString("20000000-0000-0000-0000-000000000003");

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired
    private TestRestTemplate rest;

    @Test
    @DisplayName("queues one marking task per essay, with the words the candidate wrote")
    void queuesOneTaskPerEssay() {
        UUID attemptId = submittedWritingAttempt("A short essay of exactly seven words.");

        List<JsonNode> tasks = awaitQueue(attemptId);

        assertThat(tasks).hasSize(2);
        assertThat(tasks.get(0).get("taskNumber").asInt()).isEqualTo(1);
        assertThat(tasks.get(1).get("taskNumber").asInt()).isEqualTo(2);
        assertThat(tasks.get(0).get("wordCount").asInt()).isEqualTo(7);
        assertThat(tasks.get(0).get("status").stringValue()).isEqualTo("PendingReview");
    }

    @Test
    @DisplayName("derives the overall band from the four criteria, rounded to a half band")
    void derivesOverallBandFromCriteria() {
        UUID attemptId = submittedWritingAttempt("An essay.");
        List<JsonNode> tasks = awaitQueue(attemptId);

        // 6.5 + 6.0 + 7.0 + 6.5 = 26.0, averaging 6.5 exactly.
        JsonNode marked = mark(tasks.get(0), Map.of(
                "mode", "Criteria",
                "taskAchievement", 6.5, "coherenceCohesion", 6.0,
                "lexicalResource", 7.0, "grammaticalRange", 6.5,
                "feedback", "  Clear structure.  ")).getBody();

        assertThat(marked.get("outcome").stringValue()).isEqualTo("Marked");
        JsonNode submission = marked.get("submission");
        assertThat(submission.get("overallBand").decimalValue()).isEqualByComparingTo("6.5");
        assertThat(submission.get("mode").stringValue()).isEqualTo("Criteria");
        // Trimmed, because a marker's stray spacing is not feedback.
        assertThat(submission.get("feedback").stringValue()).isEqualTo("Clear structure.");
        assertThat(submission.get("markedBy").stringValue()).isEqualTo("MARKER@IELTS.TEST");
    }

    @Test
    @DisplayName("refuses a band that is not a half band between 0 and 9")
    void refusesAnImpossibleBand() {
        UUID attemptId = submittedWritingAttempt("An essay.");
        JsonNode task = awaitQueue(attemptId).get(0);

        for (String band : List.of("9.5", "-1", "6.25")) {
            ResponseEntity<JsonNode> response =
                    mark(task, Map.of("mode", "Overall", "overallBand", new java.math.BigDecimal(band)));
            assertThat(response.getStatusCode()).as("band %s", band).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(response.getBody().get("outcome").stringValue()).isEqualTo("Rejected");
        }
    }

    @Test
    @DisplayName("shows the candidate no Writing band until every task is marked")
    void showsNoBandUntilEveryTaskIsMarked() {
        UUID attemptId = submittedWritingAttempt("An essay.");
        List<JsonNode> tasks = awaitQueue(attemptId);

        mark(tasks.get(0), Map.of("mode", "Overall", "overallBand", 6.0));

        // One task marked is not a result: the report still has nothing to show.
        JsonNode report = awaitObjectiveReport(attemptId);
        assertThat(report.get("writing").isNull()).isTrue();

        // Task 2 counts double, so 6.0 and 7.5 average to 7.0.
        mark(tasks.get(1), Map.of("mode", "Overall", "overallBand", 7.5));

        JsonNode complete = awaitWritingMark(attemptId);
        assertThat(complete.get("overallBand").decimalValue()).isEqualByComparingTo("7");
        assertThat(complete.get("tasks").size()).isEqualTo(2);
    }

    @Test
    @DisplayName("keeps a marked task out of the pending queue")
    void keepsAMarkedTaskOutOfThePendingQueue() {
        UUID attemptId = submittedWritingAttempt("An essay.");
        List<JsonNode> tasks = awaitQueue(attemptId);
        String markedId = tasks.get(0).get("id").stringValue();

        mark(tasks.get(0), Map.of("mode", "Overall", "overallBand", 6.0));

        List<JsonNode> pending = queue("?status=PendingReview", attemptId);
        assertThat(pending).extracting(item -> item.get("id").stringValue()).doesNotContain(markedId);
        assertThat(queue("", attemptId)).hasSize(2);
    }

    private UUID submittedWritingAttempt(String essay) {
        JsonNode created = rest.postForEntity("/api/attempts", Map.of(
                "examId", EXAM_ID.toString(),
                "examVersionId", VERSION_ID.toString(),
                "candidateName", "Writer",
                "sectionType", "Writing"), JsonNode.class).getBody();
        UUID attemptId = UUID.fromString(created.get("attemptId").stringValue());
        JsonNode started = rest.postForEntity(
                "/api/attempts/" + attemptId + "/start", Map.of(), JsonNode.class).getBody();

        List<Map<String, Object>> mutations = new ArrayList<>();
        started.get("snapshot").get("sections").forEach(section -> {
            if (!"Writing".equals(section.get("type").stringValue())) {
                return;
            }
            section.get("parts").forEach(part -> part.get("questionGroups").forEach(group ->
                    group.get("questions").forEach(question -> mutations.add(Map.of(
                            "questionId", question.get("id").stringValue(),
                            "value", essay)))));
        });

        rest.postForEntity("/api/attempts/" + attemptId + "/answers/batch", Map.of(
                "clientInstanceId", "writer",
                "sequence", 1,
                "answerMutations", mutations,
                "reviewMutations", List.of()), JsonNode.class);
        rest.postForEntity("/api/attempts/" + attemptId + "/submit",
                Map.of("idempotencyKey", "writing-key-" + attemptId), JsonNode.class);
        return attemptId;
    }

    private List<JsonNode> awaitQueue(UUID attemptId) {
        Awaitility.await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(200))
                .until(() -> queue("", attemptId).size() == 2);
        return queue("", attemptId);
    }

    private List<JsonNode> queue(String query, UUID attemptId) {
        JsonNode body = rest.exchange("/api/admin/marking/writing" + query, HttpMethod.GET,
                new HttpEntity<>(adminHeaders()), JsonNode.class).getBody();
        List<JsonNode> items = new ArrayList<>();
        body.get("items").forEach(item -> {
            if (item.get("attemptId").stringValue().equals(attemptId.toString())) {
                items.add(item);
            }
        });
        items.sort(Comparator.comparingInt(item -> item.get("taskNumber").asInt()));
        return items;
    }

    private ResponseEntity<JsonNode> mark(JsonNode task, Map<String, Object> command) {
        return rest.exchange("/api/admin/marking/writing/" + task.get("id").stringValue(),
                HttpMethod.PUT, new HttpEntity<>(command, adminHeaders()), JsonNode.class);
    }

    private JsonNode awaitObjectiveReport(UUID attemptId) {
        Awaitility.await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(200)).until(() ->
                rest.getForEntity("/api/reports/attempts/" + attemptId, JsonNode.class)
                        .getStatusCode() == HttpStatus.OK);
        return rest.getForEntity("/api/reports/attempts/" + attemptId, JsonNode.class).getBody();
    }

    private JsonNode awaitWritingMark(UUID attemptId) {
        Awaitility.await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(200)).until(() -> {
            JsonNode report = rest.getForEntity("/api/reports/attempts/" + attemptId, JsonNode.class).getBody();
            return report != null && report.get("writing") != null && !report.get("writing").isNull();
        });
        return rest.getForEntity("/api/reports/attempts/" + attemptId, JsonNode.class).getBody().get("writing");
    }

    private HttpHeaders adminHeaders() {
        JsonNode login = rest.postForEntity("/api/admin/auth/login",
                Map.of("email", "marker@ielts.test", "password", "seed-marker-password"), JsonNode.class).getBody();
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(login.get("token").stringValue());
        return headers;
    }
}
