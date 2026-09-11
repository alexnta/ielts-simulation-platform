package com.ielts.api.scoring;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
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
        // A queue labelled with who sat the paper needs a candidate who signed
        // in, so this class issues candidate tokens as well as staff ones.
        "ielts.candidate.jwt.secret-key=integration-test-candidate-jwt-secret-32ch",
        "ielts.rate-limiting.sign-in-permit-limit=1000",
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
        // The marker of record reads as the address was configured, not as the
        // upper-cased key the lookup is built on.
        assertThat(submission.get("markedBy").stringValue()).isEqualTo("marker@ielts.test");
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
    @DisplayName("keeps a half-marked attempt in the pending queue, showing the band the first task already has")
    void keepsAHalfMarkedAttemptInThePendingQueue() {
        UUID attemptId = submittedWritingAttempt("An essay.");
        List<JsonNode> tasks = awaitQueue(attemptId);

        mark(tasks.get(0), Map.of("mode", "Overall", "overallBand", 6.0));

        // Task 2 is still pending, so the attempt stays in the queue -- and it
        // brings Task 1's band with it. Marking Task 2 blind to Task 1 is the
        // thing the grouping exists to prevent.
        JsonNode pending = queuedAttempt("?status=PendingReview", attemptId);
        assertThat(pending).isNotNull();
        assertThat(pending.get("status").stringValue()).isEqualTo("PartiallyMarked");
        assertThat(pending.get("markedTaskCount").asInt()).isEqualTo(1);
        assertThat(pending.get("taskCount").asInt()).isEqualTo(2);
        assertThat(pending.get("tasks").get(0).get("overallBand").decimalValue()).isEqualByComparingTo("6");
        assertThat(pending.get("tasks").get(1).get("overallBand").isNull()).isTrue();
    }

    @Test
    @DisplayName("drops an attempt from the pending queue once every task is marked")
    void dropsAFullyMarkedAttemptFromThePendingQueue() {
        UUID attemptId = submittedWritingAttempt("An essay.");
        List<JsonNode> tasks = awaitQueue(attemptId);

        mark(tasks.get(0), Map.of("mode", "Overall", "overallBand", 6.0));
        mark(tasks.get(1), Map.of("mode", "Overall", "overallBand", 7.0));

        assertThat(queuedAttempt("?status=PendingReview", attemptId)).isNull();
        JsonNode all = queuedAttempt("", attemptId);
        assertThat(all.get("status").stringValue()).isEqualTo("Marked");
        assertThat(all.get("markedTaskCount").asInt()).isEqualTo(2);
    }

    @Test
    @DisplayName("labels each paper with the candidate who sat it and the exam it came from")
    void labelsEachPaperWithCandidateAndExam() {
        String email = "marked-" + UUID.randomUUID() + "@ielts.test";
        String surname = "Nguyen" + UUID.randomUUID().toString().substring(0, 8);
        String displayName = "Tran Thi " + surname;
        ResponseEntity<JsonNode> registered = rest.postForEntity("/api/candidates/register",
                Map.of("email", email, "displayName", displayName, "password", "candidate-password-1"),
                JsonNode.class);
        assertThat(registered.getStatusCode()).as("register: %s", registered.getBody()).isEqualTo(HttpStatus.CREATED);
        ResponseEntity<JsonNode> signedIn = rest.postForEntity("/api/candidates/auth/login",
                Map.of("email", email, "password", "candidate-password-1"), JsonNode.class);
        assertThat(signedIn.getStatusCode()).as("login: %s", signedIn.getBody()).isEqualTo(HttpStatus.OK);
        String token = signedIn.getBody().get("token").stringValue();

        UUID attemptId = submittedWritingAttempt("An essay.", token);
        awaitQueue(attemptId);

        JsonNode attempt = queuedAttempt("", attemptId);
        assertThat(attempt.get("candidateName").stringValue()).isEqualTo(displayName);
        // The address as the candidate typed it: a marker reading a queue should
        // not be shown SOMEBODY@EXAMPLE.COM.
        assertThat(attempt.get("candidateEmail").stringValue()).isEqualTo(email);
        assertThat(attempt.get("examCode").stringValue()).isNotBlank();
        assertThat(attempt.get("examId").stringValue()).isEqualTo(EXAM_ID.toString());

        // The marker can find that paper by the name on it, whatever they type it
        // in, and can narrow to its exam.
        assertThat(queuedAttempt("?q=" + surname, attemptId)).isNotNull();
        assertThat(queuedAttempt("?q=" + surname.toUpperCase(), attemptId)).isNotNull();
        assertThat(queuedAttempt("?examId=" + EXAM_ID, attemptId)).isNotNull();

        // And a search that matches nobody returns it to no one.
        assertThat(queuedAttempt("?q=no-such-candidate", attemptId)).isNull();
        assertThat(queuedAttempt("?examId=" + UUID.randomUUID(), attemptId)).isNull();
    }


    @Test
    @DisplayName("pages the marking queue at sitting level and reports the total count")
    void pagesTheQueueAtSittingLevel() {
        String marker = "page-" + UUID.randomUUID();
        List<UUID> attempts = new ArrayList<>();
        for (int index = 0; index < 3; index++) {
            String token = registerAndSignInCandidate(marker + "-student-" + index + "@ielts.test",
                    "Paged Candidate " + marker + " " + index);
            attempts.add(submittedWritingAttempt("Paged essay " + index + ".", token));
        }
        attempts.forEach(this::awaitQueue);

        JsonNode first = queuePage("?status=PendingReview&q=" + encode(marker) + "&page=0&size=2");
        assertThat(first.get("page").asInt()).isZero();
        assertThat(first.get("size").asInt()).isEqualTo(2);
        assertThat(first.get("totalCount").asLong()).isEqualTo(3);
        assertThat(first.get("attempts")).hasSize(2);
        first.get("attempts").forEach(row -> assertThat(row.get("tasks")).hasSize(2));
        assertThat(examOptionIds(first.get("examOptions"))).contains(EXAM_ID.toString());

        JsonNode emptySearch = queuePage("?status=Marked&q=" + encode("no-match-" + marker) + "&page=9&size=2");
        assertThat(emptySearch.get("attempts")).isEmpty();
        assertThat(emptySearch.get("totalCount").asLong()).isZero();
        // The facet is the visible Writing-exam set, not the current page, status or search result.
        assertThat(examOptionIds(emptySearch.get("examOptions"))).contains(EXAM_ID.toString());

        JsonNode second = queuePage("?status=PendingReview&q=" + encode(marker) + "&page=1&size=2");
        assertThat(second.get("page").asInt()).isEqualTo(1);
        assertThat(second.get("totalCount").asLong()).isEqualTo(3);
        assertThat(second.get("attempts")).hasSize(1);
    }

    @Test
    @DisplayName("paged status filters keep all tasks for a mixed-status sitting")
    void pagedStatusFiltersKeepTheWholeSitting() {
        String marker = "mixed-" + UUID.randomUUID();
        String token = registerAndSignInCandidate(marker + "@ielts.test", "Mixed Candidate " + marker);
        UUID attemptId = submittedWritingAttempt("A mixed-status essay.", token);
        List<JsonNode> tasks = awaitQueue(attemptId);
        mark(tasks.get(0), Map.of("mode", "Overall", "overallBand", 6.0));

        JsonNode body = queuePage("?status=PendingReview&q=" + encode(marker) + "&page=0&size=10");
        assertThat(body.get("totalCount").asLong()).isEqualTo(1);
        JsonNode attempt = body.get("attempts").get(0);
        assertThat(attempt.get("attemptId").stringValue()).isEqualTo(attemptId.toString());
        assertThat(attempt.get("status").stringValue()).isEqualTo("PartiallyMarked");
        assertThat(attempt.get("markedTaskCount").asInt()).isEqualTo(1);
        assertThat(attempt.get("tasks")).hasSize(2);
        assertThat(attempt.get("tasks").get(0).get("status").stringValue()).isEqualTo("Marked");
        assertThat(attempt.get("tasks").get(1).get("status").stringValue()).isEqualTo("PendingReview");
    }

    @Test
    @DisplayName("paged queue refuses invalid page bounds")
    void pagedQueueRefusesInvalidBounds() {
        for (String query : List.of("?page=-1&size=25", "?page=0&size=0", "?page=0&size=101")) {
            ResponseEntity<JsonNode> response = rest.exchange("/api/admin/marking/writing/page" + query,
                    HttpMethod.GET, new HttpEntity<>(adminHeaders()), JsonNode.class);
            assertThat(response.getStatusCode()).as(query).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(response.getBody().get("error").stringValue()).contains("size");
        }
    }

    @Test
    @DisplayName("leaves the name blank for a walk-in sitting nobody signed in for")
    void leavesTheNameBlankForAWalkInSitting() {
        UUID attemptId = submittedWritingAttempt("An essay.");
        awaitQueue(attemptId);

        JsonNode attempt = queuedAttempt("", attemptId);
        assertThat(attempt.get("candidateName").isNull()).isTrue();
        assertThat(attempt.get("candidateEmail").isNull()).isTrue();
        // The exam is still known: only the person is missing.
        assertThat(attempt.get("examCode").stringValue()).isNotBlank();
    }

    @Test
    @DisplayName("keeps a comment against each criterion, and drops them when the mark becomes one band")
    void keepsFeedbackAgainstEachCriterion() {
        UUID attemptId = submittedWritingAttempt("An essay.");
        JsonNode task = awaitQueue(attemptId).get(0);

        mark(task, Map.of(
                "mode", "Criteria",
                "taskAchievement", 6.5, "coherenceCohesion", 6.0,
                "lexicalResource", 7.0, "grammaticalRange", 6.5,
                "feedback", "Solid overall.",
                "criterionFeedback", Map.of(
                        "taskAchievement", "Both parts answered, the second only briefly.",
                        "lexicalResource", "Good range; watch collocation.")));

        JsonNode saved = openTask(task);
        assertThat(saved.get("criterionFeedback").get("taskAchievement").stringValue())
                .isEqualTo("Both parts answered, the second only briefly.");
        assertThat(saved.get("criterionFeedback").get("lexicalResource").stringValue())
                .isEqualTo("Good range; watch collocation.");
        // Not written is null, not an empty string: the marker said nothing here.
        assertThat(saved.get("criterionFeedback").get("grammaticalRange").isNull()).isTrue();

        // And a box the form submitted empty is the same as one never sent. The
        // console posts "" for every untouched box, so without trimming, a
        // candidate would be shown a blank comment against that criterion.
        mark(task, Map.of(
                "mode", "Criteria",
                "taskAchievement", 6.0, "coherenceCohesion", 6.0,
                "lexicalResource", 6.0, "grammaticalRange", 6.0,
                "feedback", "Second pass.",
                "criterionFeedback", Map.of(
                        "taskAchievement", "Still thin.",
                        "coherenceCohesion", "",
                        "lexicalResource", "   ",
                        "grammaticalRange", "")));

        JsonNode trimmed = openTask(task).get("criterionFeedback");
        assertThat(trimmed.get("taskAchievement").stringValue()).isEqualTo("Still thin.");
        assertThat(trimmed.get("coherenceCohesion").isNull()).isTrue();
        assertThat(trimmed.get("lexicalResource").isNull()).isTrue();
        assertThat(trimmed.get("grammaticalRange").isNull()).isTrue();

        // A single overall band has no four-way breakdown for those comments to
        // describe, so re-marking that way clears them rather than leaving advice
        // about bands the candidate was not given.
        mark(task, Map.of("mode", "Overall", "overallBand", 7.0, "feedback", "Reconsidered."));
        assertThat(openTask(task).get("criterionFeedback").isNull()).isTrue();
    }

    @Test
    @DisplayName("keeps a marker's note against a quoted piece of the essay, until it is removed")
    void keepsNotesAgainstQuotedText() {
        UUID attemptId = submittedWritingAttempt("The chart shows a steady rise across the period.");
        JsonNode task = awaitQueue(attemptId).get(0);
        String taskId = task.get("id").stringValue();

        ResponseEntity<JsonNode> created = rest.exchange(
                "/api/admin/marking/writing/" + taskId + "/annotations", HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "quote", "a steady rise",
                        "prefix", "The chart shows ",
                        "suffix", " across the period.",
                        "comment", "Good, but say over what period."), adminHeaders()),
                JsonNode.class);

        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.OK);
        String annotationId = created.getBody().get("annotation").get("id").stringValue();
        assertThat(created.getBody().get("annotation").get("createdBy").stringValue())
                .isEqualTo("marker@ielts.test");

        JsonNode notes = openTask(task).get("annotations");
        assertThat(notes.size()).isEqualTo(1);
        assertThat(notes.get(0).get("quote").stringValue()).isEqualTo("a steady rise");
        assertThat(notes.get(0).get("comment").stringValue()).isEqualTo("Good, but say over what period.");

        ResponseEntity<JsonNode> removed = rest.exchange(
                "/api/admin/marking/writing/" + taskId + "/annotations/" + annotationId,
                HttpMethod.DELETE, new HttpEntity<>(adminHeaders()), JsonNode.class);

        assertThat(removed.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(openTask(task).get("annotations").size()).isEqualTo(0);
    }

    @Test
    @DisplayName("refuses a note with no quote or no comment")
    void refusesAnEmptyNote() {
        UUID attemptId = submittedWritingAttempt("An essay.");
        String taskId = awaitQueue(attemptId).get(0).get("id").stringValue();

        for (Map<String, String> body : List.of(
                Map.of("quote", "", "comment", "something"),
                Map.of("quote", "An essay.", "comment", "   "))) {
            ResponseEntity<JsonNode> response = rest.exchange(
                    "/api/admin/marking/writing/" + taskId + "/annotations", HttpMethod.POST,
                    new HttpEntity<>(body, adminHeaders()), JsonNode.class);
            assertThat(response.getStatusCode()).as("body %s", body).isEqualTo(HttpStatus.BAD_REQUEST);
        }
    }

    @Test
    @DisplayName("lets staff read the report for a sitting they are marking")
    void staffMayReadTheReportBehindAnEssay() {
        UUID attemptId = submittedWritingAttempt("An essay.");
        awaitQueue(attemptId);

        // Nobody signed in for this sitting, so it is readable without a token;
        // what matters is that a staff token is not turned away.
        ResponseEntity<JsonNode> asStaff = rest.exchange("/api/reports/attempts/" + attemptId,
                HttpMethod.GET, new HttpEntity<>(adminHeaders()), JsonNode.class);

        assertThat(asStaff.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(asStaff.getBody().get("attemptId").stringValue()).isEqualTo(attemptId.toString());
    }


    private JsonNode queuePage(String query) {
        return rest.exchange("/api/admin/marking/writing/page" + query, HttpMethod.GET,
                new HttpEntity<>(adminHeaders()), JsonNode.class).getBody();
    }

    private String registerAndSignInCandidate(String email, String displayName) {
        ResponseEntity<JsonNode> registered = rest.postForEntity("/api/candidates/register",
                Map.of("email", email, "displayName", displayName, "password", "candidate-password-1"),
                JsonNode.class);
        assertThat(registered.getStatusCode()).as("register: %s", registered.getBody()).isEqualTo(HttpStatus.CREATED);
        ResponseEntity<JsonNode> signedIn = rest.postForEntity("/api/candidates/auth/login",
                Map.of("email", email, "password", "candidate-password-1"), JsonNode.class);
        assertThat(signedIn.getStatusCode()).as("login: %s", signedIn.getBody()).isEqualTo(HttpStatus.OK);
        return signedIn.getBody().get("token").stringValue();
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static List<String> examOptionIds(JsonNode options) {
        List<String> ids = new ArrayList<>();
        options.forEach(option -> ids.add(option.get("id").stringValue()));
        return ids;
    }

    /** Re-opens one queued task, which is where the saved detail is visible. */
    private JsonNode openTask(JsonNode task) {
        return rest.exchange("/api/admin/marking/writing/" + task.get("id").stringValue(),
                HttpMethod.GET, new HttpEntity<>(adminHeaders()), JsonNode.class).getBody();
    }

    private UUID submittedWritingAttempt(String essay) {
        return submittedWritingAttempt(essay, null);
    }

    private UUID submittedWritingAttempt(String essay, String candidateToken) {
        HttpHeaders headers = new HttpHeaders();
        if (candidateToken != null) {
            headers.setBearerAuth(candidateToken);
        }
        JsonNode created = rest.exchange("/api/attempts", HttpMethod.POST, new HttpEntity<>(Map.of(
                "examId", EXAM_ID.toString(),
                "examVersionId", VERSION_ID.toString(),
                "candidateName", "Writer",
                "sectionType", "Writing"), headers), JsonNode.class).getBody();
        UUID attemptId = UUID.fromString(created.get("attemptId").stringValue());
        // Once a candidate signed in, the attempt is theirs alone: every later
        // call has to carry their token or the server answers not-found.
        JsonNode started = rest.exchange("/api/attempts/" + attemptId + "/start", HttpMethod.POST,
                new HttpEntity<>(Map.of(), headers), JsonNode.class).getBody();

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

        rest.exchange("/api/attempts/" + attemptId + "/answers/batch", HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "clientInstanceId", "writer",
                        "sequence", 1,
                        "answerMutations", mutations,
                        "reviewMutations", List.of()), headers), JsonNode.class);
        rest.exchange("/api/attempts/" + attemptId + "/submit", HttpMethod.POST,
                new HttpEntity<>(Map.of("idempotencyKey", "writing-key-" + attemptId), headers), JsonNode.class);
        return attemptId;
    }

    private List<JsonNode> awaitQueue(UUID attemptId) {
        Awaitility.await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(200))
                .until(() -> queue("", attemptId).size() == 2);
        return queue("", attemptId);
    }

    /** The tasks of one attempt, in task order, or empty when it is not queued. */
    private List<JsonNode> queue(String query, UUID attemptId) {
        JsonNode attempt = queuedAttempt(query, attemptId);
        List<JsonNode> items = new ArrayList<>();
        if (attempt != null) {
            attempt.get("tasks").forEach(items::add);
        }
        items.sort(Comparator.comparingInt(item -> item.get("taskNumber").asInt()));
        return items;
    }

    /** The queue row for one attempt, or null when the filter excludes it. */
    private JsonNode queuedAttempt(String query, UUID attemptId) {
        JsonNode body = rest.exchange("/api/admin/marking/writing" + query, HttpMethod.GET,
                new HttpEntity<>(adminHeaders()), JsonNode.class).getBody();
        for (JsonNode attempt : body.get("attempts")) {
            if (attempt.get("attemptId").stringValue().equals(attemptId.toString())) {
                return attempt;
            }
        }
        return null;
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
