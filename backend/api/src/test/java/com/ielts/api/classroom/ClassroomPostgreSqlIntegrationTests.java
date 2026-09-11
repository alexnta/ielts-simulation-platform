package com.ielts.api.classroom;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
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
 * Classes, and the line a class draws around what a teacher may see.
 *
 * <p>The point of most of these is the negative: before Classroom existed,
 * staff meant staff and any member of it could read any attempt in the
 * deployment. A teacher is trusted with their own students and with nobody
 * else's, so the tests that matter most here are the ones where a teacher asks
 * for something and is told it does not exist.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
        "ielts.admin.jwt.secret-key=integration-test-admin-jwt-secret-key-32ch",
        "ielts.candidate.jwt.secret-key=integration-test-candidate-jwt-secret-32ch",
        "ielts.admin.seed.email=head@ielts.test",
        "ielts.admin.seed.password=seed-staff-password",
        "ielts.rate-limiting.public-api-permit-limit=10000",
        "ielts.rate-limiting.admin-login-permit-limit=1000",
        "ielts.rate-limiting.sign-in-permit-limit=1000",
        "spring.data.redis.host=127.0.0.1",
        "spring.data.redis.port=1"
})
class ClassroomPostgreSqlIntegrationTests {

    private static final UUID EXAM_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID VERSION_ID = UUID.fromString("20000000-0000-0000-0000-000000000003");

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired
    private TestRestTemplate rest;

    @Test
    @DisplayName("a teacher opens a class, a student joins it with the code, and the paper set for it shows up")
    void aClassTakesAStudentAndAPaper() {
        String teacher = signInAsNewTeacher();
        JsonNode created = createClass(teacher, "Evening Academic Group");
        UUID classId = UUID.fromString(created.get("classId").stringValue());
        String joinCode = created.get("joinCode").stringValue();

        assertThat(joinCode).hasSize(6);
        assertThat(created.get("studentCount").asInt()).isZero();

        String student = registerAndSignIn("student-a");
        ResponseEntity<JsonNode> joined = join(student, joinCode);
        assertThat(joined.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(joined.getBody().get("name").stringValue()).isEqualTo("Evening Academic Group");
        // A student's view of their own class is not a way to hand out its code.
        assertThat(joined.getBody().has("joinCode")).isFalse();

        assertThat(assign(teacher, classId).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        JsonNode mine = rest.exchange("/api/classes/mine", HttpMethod.GET,
                new HttpEntity<>(bearer(student)), JsonNode.class).getBody();
        assertThat(mine).hasSize(1);
        JsonNode assignments = mine.get(0).get("assignments");
        assertThat(assignments).hasSize(1);
        assertThat(assignments.get(0).get("examVersionId").stringValue()).isEqualTo(VERSION_ID.toString());
        // Labelled through Catalog rather than copied into this module.
        assertThat(assignments.get(0).get("examCode").stringValue()).isNotBlank();

        JsonNode details = get(teacher, "/api/admin/classes/" + classId);
        assertThat(details.get("roster")).hasSize(1);
        assertThat(details.get("roster").get(0).get("email").stringValue()).contains("student-a");
    }

    @Test
    @DisplayName("joining twice is joining once")
    void joiningTwiceIsJoiningOnce() {
        String teacher = signInAsNewTeacher();
        JsonNode created = createClass(teacher, "Repeat Joiners");
        String student = registerAndSignIn("student-twice");

        join(student, created.get("joinCode").stringValue());
        join(student, created.get("joinCode").stringValue());

        JsonNode details = get(teacher, "/api/admin/classes/" + created.get("classId").stringValue());
        assertThat(details.get("roster")).hasSize(1);
    }

    @Test
    @DisplayName("a rotated code closes the old door and leaves the room as it was")
    void rotatingTheCodeKeepsTheRoster() {
        String teacher = signInAsNewTeacher();
        JsonNode created = createClass(teacher, "Rotating");
        UUID classId = UUID.fromString(created.get("classId").stringValue());
        String firstCode = created.get("joinCode").stringValue();

        String student = registerAndSignIn("student-before-rotation");
        join(student, firstCode);

        JsonNode rotated = rest.exchange("/api/admin/classes/" + classId + "/join-code", HttpMethod.POST,
                new HttpEntity<>(Map.of(), bearer(teacher)), JsonNode.class).getBody();
        String secondCode = rotated.get("joinCode").stringValue();
        assertThat(secondCode).isNotEqualTo(firstCode);

        // The student already in stays in: the code is the door, not the register.
        assertThat(rotated.get("studentCount").asInt()).isEqualTo(1);

        String latecomer = registerAndSignIn("student-after-rotation");
        assertThat(join(latecomer, firstCode).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(join(latecomer, secondCode).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("an archived class stops taking students, and says no more than an unknown code does")
    void anArchivedClassRefusesJoins() {
        String teacher = signInAsNewTeacher();
        JsonNode created = createClass(teacher, "Finished Term");
        UUID classId = UUID.fromString(created.get("classId").stringValue());
        String joinCode = created.get("joinCode").stringValue();

        rest.exchange("/api/admin/classes/" + classId + "/archived", HttpMethod.PUT,
                new HttpEntity<>(Map.of("archived", true), bearer(teacher)), JsonNode.class);

        String student = registerAndSignIn("student-too-late");
        ResponseEntity<JsonNode> refused = join(student, joinCode);
        ResponseEntity<JsonNode> nonsense = join(student, "ZZZZZZ");

        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(refused.getBody().get("error").stringValue())
                .isEqualTo(nonsense.getBody().get("error").stringValue());
    }

    @Test
    @DisplayName("the code is typed by a person, so case and spaces are not the student's problem")
    void aJoinCodeIsForgivingOfHowItIsTyped() {
        String teacher = signInAsNewTeacher();
        JsonNode created = createClass(teacher, "Typed By Hand");
        String joinCode = created.get("joinCode").stringValue();

        String student = registerAndSignIn("student-typing");
        assertThat(join(student, " " + joinCode.toLowerCase() + " ").getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("another teacher's class does not exist as far as this teacher is concerned")
    void aTeacherCannotReachAnotherTeachersClass() {
        String owner = signInAsNewTeacher();
        String stranger = signInAsNewTeacher();
        UUID classId = UUID.fromString(createClass(owner, "Not Yours").get("classId").stringValue());

        assertThat(status(stranger, "/api/admin/classes/" + classId)).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(status(stranger, "/api/admin/classes/" + classId + "/results")).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(rest.exchange("/api/admin/classes/" + classId, HttpMethod.PUT,
                new HttpEntity<>(Map.of("name", "Mine now"), bearer(stranger)), JsonNode.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        // And their own list does not mention it.
        JsonNode theirs = get(stranger, "/api/admin/classes");
        assertThat(theirs).isEmpty();
    }

    @Test
    @DisplayName("an administrator can find any class, because supporting a teacher means finding theirs")
    void anAdministratorSeesEveryClass() {
        String teacher = signInAsNewTeacher();
        UUID classId = UUID.fromString(createClass(teacher, "Supported").get("classId").stringValue());

        String head = signIn("head@ielts.test", "seed-staff-password");
        assertThat(status(head, "/api/admin/classes/" + classId)).isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("a teacher reads their own student's report and nobody else's")
    void aTeacherSeesOnlyTheirOwnStudentsResult() {
        String teacher = signInAsNewTeacher();
        String stranger = signInAsNewTeacher();
        JsonNode created = createClass(teacher, "Reporting Class");
        String student = registerAndSignIn("student-with-a-result");
        join(student, created.get("joinCode").stringValue());

        UUID attemptId = submittedReadingAttempt(student);
        // Grading runs through the outbox, so the report exists a moment after
        // the submit rather than with it.
        awaitReport(student, attemptId);

        assertThat(status(teacher, "/api/reports/attempts/" + attemptId)).isEqualTo(HttpStatus.OK);
        assertThat(status(stranger, "/api/reports/attempts/" + attemptId)).isEqualTo(HttpStatus.NOT_FOUND);
        // Unchanged for the roles that were already trusted with the whole
        // deployment: this narrowed what a teacher may see, not what staff may.
        assertThat(status(signIn("head@ielts.test", "seed-staff-password"),
                "/api/reports/attempts/" + attemptId)).isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("a paper nobody signed in for is in nobody's class, so no teacher may open it")
    void aWalkInPaperBelongsToNoTeacher() {
        String teacher = signInAsNewTeacher();
        createClass(teacher, "Has A Class");
        UUID walkIn = submittedReadingAttempt(null);
        awaitReport(null, walkIn);

        assertThat(status(teacher, "/api/reports/attempts/" + walkIn)).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("the register shows a cell for a paper nobody has started")
    void theRegisterShowsWhatHasNotBeenSat() {
        String teacher = signInAsNewTeacher();
        JsonNode created = createClass(teacher, "Register");
        UUID classId = UUID.fromString(created.get("classId").stringValue());
        String student = registerAndSignIn("student-not-started");
        join(student, created.get("joinCode").stringValue());
        assign(teacher, classId);

        JsonNode register = get(teacher, "/api/admin/classes/" + classId + "/results");
        assertThat(register.get("roster")).hasSize(1);
        assertThat(register.get("assignments")).hasSize(1);
        assertThat(register.get("cells")).hasSize(1);

        JsonNode cell = register.get("cells").get(0);
        assertThat(cell.get("status").stringValue()).isEqualTo("NotStarted");
        assertThat(cell.get("attemptId").isNull()).isTrue();
        assertThat(cell.get("band").isNull()).isTrue();
    }

    @Test
    @DisplayName("the register carries the band once the paper is marked")
    void theRegisterCarriesTheBand() {
        String teacher = signInAsNewTeacher();
        JsonNode created = createClass(teacher, "Marked Register");
        UUID classId = UUID.fromString(created.get("classId").stringValue());
        String student = registerAndSignIn("student-sat-it");
        join(student, created.get("joinCode").stringValue());
        assign(teacher, classId);
        UUID attemptId = submittedReadingAttempt(student);

        JsonNode cell = awaitBandedCell(teacher, classId);
        assertThat(cell.get("attemptId").stringValue()).isEqualTo(attemptId.toString());
        assertThat(cell.get("status").stringValue()).isEqualTo("Submitted");
        assertThat(cell.get("objectiveQuestionCount").asInt()).isPositive();
        // The headline and the counts behind it, never which questions were wrong.
        assertThat(cell.has("questions")).isFalse();
    }

    @Test
    @DisplayName("a teacher marks their own class's essays and cannot reach another class's")
    void theMarkingQueueIsNarrowedToATeachersOwnStudents() {
        String teacher = signInAsNewTeacher();
        String stranger = signInAsNewTeacher();
        JsonNode created = createClass(teacher, "Marking Class");
        String student = registerAndSignIn("student-essayist");
        join(student, created.get("joinCode").stringValue());

        UUID attemptId = submittedWritingAttempt(student);
        UUID submissionId = awaitQueuedSubmission(teacher, attemptId);

        // The teacher whose student it is sees it; the other teacher's queue is
        // empty rather than filtered down to nothing they can open.
        JsonNode strangersQueue = get(stranger, "/api/admin/marking/writing").get("attempts");
        assertThat(idsIn(strangersQueue)).doesNotContain(attemptId.toString());
        JsonNode strangersPage = get(stranger, "/api/admin/marking/writing/page?page=0&size=10");
        assertThat(strangersPage.get("totalCount").asLong()).isZero();
        assertThat(idsIn(strangersPage.get("attempts"))).doesNotContain(attemptId.toString());
        assertThat(optionIdsIn(strangersPage.get("examOptions"))).doesNotContain(EXAM_ID.toString());

        assertThat(status(stranger, "/api/admin/marking/writing/" + submissionId))
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(rest.exchange("/api/admin/marking/writing/" + submissionId, HttpMethod.PUT,
                new HttpEntity<>(Map.of("overallBand", 7.0, "feedback", "Taking someone else's class."),
                        bearer(stranger)), JsonNode.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        // An administrator still marks for the whole deployment.
        String head = signIn("head@ielts.test", "seed-staff-password");
        JsonNode headQueue = get(head, "/api/admin/marking/writing").get("attempts");
        assertThat(idsIn(headQueue)).contains(attemptId.toString());
        JsonNode headPage = get(head, "/api/admin/marking/writing/page?page=0&size=10");
        assertThat(idsIn(headPage.get("attempts"))).contains(attemptId.toString());
        assertThat(optionIdsIn(headPage.get("examOptions"))).contains(EXAM_ID.toString());
    }

    private UUID awaitQueuedSubmission(String teacherToken, UUID attemptId) {
        for (int attempt = 0; attempt < 40; attempt++) {
            JsonNode queue = get(teacherToken, "/api/admin/marking/writing").get("attempts");
            for (JsonNode row : queue) {
                if (attemptId.toString().equals(row.get("attemptId").stringValue())) {
                    return UUID.fromString(row.get("tasks").get(0).get("id").stringValue());
                }
            }
            sleep();
        }
        throw new AssertionError("The essay for " + attemptId + " never reached the queue.");
    }

    private static List<String> idsIn(JsonNode queue) {
        List<String> ids = new ArrayList<>();
        queue.forEach(row -> ids.add(row.get("attemptId").stringValue()));
        return ids;
    }

    private static List<String> optionIdsIn(JsonNode options) {
        List<String> ids = new ArrayList<>();
        options.forEach(option -> ids.add(option.get("id").stringValue()));
        return ids;
    }

    private UUID submittedWritingAttempt(String candidateToken) {
        HttpHeaders headers = bearer(candidateToken);
        JsonNode created = rest.exchange("/api/attempts", HttpMethod.POST, new HttpEntity<>(Map.of(
                "examId", EXAM_ID.toString(),
                "examVersionId", VERSION_ID.toString(),
                "candidateName", "Essayist",
                "sectionType", "Writing"), headers), JsonNode.class).getBody();
        UUID attemptId = UUID.fromString(created.get("attemptId").stringValue());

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
                            "value", "An essay written for a class.")))));
        });

        rest.exchange("/api/attempts/" + attemptId + "/answers/batch", HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "clientInstanceId", "essayist",
                        "sequence", 1,
                        "answerMutations", mutations,
                        "reviewMutations", List.of()), headers), JsonNode.class);
        rest.exchange("/api/attempts/" + attemptId + "/submit", HttpMethod.POST,
                new HttpEntity<>(Map.of("idempotencyKey", "essay-key-" + attemptId), headers), JsonNode.class);
        return attemptId;
    }

    private JsonNode awaitBandedCell(String teacher, UUID classId) {
        JsonNode cell = null;
        for (int attempt = 0; attempt < 30; attempt++) {
            JsonNode register = get(teacher, "/api/admin/classes/" + classId + "/results");
            cell = register.get("cells").get(0);
            if (!cell.get("band").isNull()) {
                return cell;
            }
            sleep();
        }
        return cell;
    }

    private static void sleep() {
        try {
            Thread.sleep(500);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /** Waits for grading to catch up, so a 404 in a test means refused and not "not yet". */
    private void awaitReport(String candidateToken, UUID attemptId) {
        HttpHeaders headers = candidateToken == null ? new HttpHeaders() : bearer(candidateToken);
        for (int attempt = 0; attempt < 40; attempt++) {
            ResponseEntity<JsonNode> response = rest.exchange("/api/reports/attempts/" + attemptId,
                    HttpMethod.GET, new HttpEntity<>(headers), JsonNode.class);
            if (response.getStatusCode() == HttpStatus.OK) {
                return;
            }
            sleep();
        }
        throw new AssertionError("The report for " + attemptId + " never arrived.");
    }

    private String signInAsNewTeacher() {
        String head = signIn("head@ielts.test", "seed-staff-password");
        String email = "teacher-" + UUID.randomUUID() + "@ielts.test";
        ResponseEntity<JsonNode> created = rest.exchange("/api/admin/users", HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "email", email,
                        "password", "teacher-password-1",
                        "role", "Teacher"), bearer(head)), JsonNode.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return signIn(email, "teacher-password-1");
    }

    private String signIn(String email, String password) {
        ResponseEntity<JsonNode> response = rest.postForEntity("/api/admin/auth/login",
                Map.of("email", email, "password", password), JsonNode.class);
        assertThat(response.getStatusCode()).as("sign in %s", email).isEqualTo(HttpStatus.OK);
        return response.getBody().get("token").stringValue();
    }

    private String registerAndSignIn(String prefix) {
        String email = prefix + "-" + UUID.randomUUID() + "@ielts.test";
        rest.postForEntity("/api/candidates/register", Map.of(
                "email", email, "displayName", "Student", "password", "student-password-1"), JsonNode.class);
        ResponseEntity<JsonNode> signedIn = rest.postForEntity("/api/candidates/auth/login",
                Map.of("email", email, "password", "student-password-1"), JsonNode.class);
        assertThat(signedIn.getStatusCode()).isEqualTo(HttpStatus.OK);
        return signedIn.getBody().get("token").stringValue();
    }

    private JsonNode createClass(String teacherToken, String name) {
        ResponseEntity<JsonNode> created = rest.exchange("/api/admin/classes", HttpMethod.POST,
                new HttpEntity<>(Map.of("name", name), bearer(teacherToken)), JsonNode.class);
        assertThat(created.getStatusCode()).as("create class: %s", created.getBody()).isEqualTo(HttpStatus.OK);
        return created.getBody();
    }

    private ResponseEntity<JsonNode> join(String studentToken, String joinCode) {
        return rest.exchange("/api/classes/join", HttpMethod.POST,
                new HttpEntity<>(Map.of("joinCode", joinCode), bearer(studentToken)), JsonNode.class);
    }

    private ResponseEntity<JsonNode> assign(String teacherToken, UUID classId) {
        return rest.exchange("/api/admin/classes/" + classId + "/assignments", HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "examId", EXAM_ID.toString(),
                        "examVersionId", VERSION_ID.toString()), bearer(teacherToken)), JsonNode.class);
    }

    private JsonNode get(String token, String path) {
        ResponseEntity<JsonNode> response = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(bearer(token)), JsonNode.class);
        assertThat(response.getStatusCode()).as("GET %s", path).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    private HttpStatus status(String token, String path) {
        return (HttpStatus) rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(bearer(token)), JsonNode.class).getStatusCode();
    }

    private UUID submittedReadingAttempt(String candidateToken) {
        HttpHeaders headers = candidateToken == null ? new HttpHeaders() : bearer(candidateToken);
        JsonNode created = rest.exchange("/api/attempts", HttpMethod.POST, new HttpEntity<>(Map.of(
                "examId", EXAM_ID.toString(),
                "examVersionId", VERSION_ID.toString(),
                "candidateName", "Sitting",
                "sectionType", "Reading"), headers), JsonNode.class).getBody();
        UUID attemptId = UUID.fromString(created.get("attemptId").stringValue());

        JsonNode started = rest.exchange("/api/attempts/" + attemptId + "/start", HttpMethod.POST,
                new HttpEntity<>(Map.of(), headers), JsonNode.class).getBody();

        List<Map<String, Object>> mutations = new ArrayList<>();
        started.get("snapshot").get("sections").forEach(section -> {
            if (!"Reading".equals(section.get("type").stringValue())) {
                return;
            }
            section.get("parts").forEach(part -> part.get("questionGroups").forEach(group ->
                    group.get("questions").forEach(question -> mutations.add(Map.of(
                            "questionId", question.get("id").stringValue(),
                            "value", "False")))));
        });

        rest.exchange("/api/attempts/" + attemptId + "/answers/batch", HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "clientInstanceId", "register",
                        "sequence", 1,
                        "answerMutations", mutations,
                        "reviewMutations", List.of()), headers), JsonNode.class);
        rest.exchange("/api/attempts/" + attemptId + "/submit", HttpMethod.POST,
                new HttpEntity<>(Map.of("idempotencyKey", "register-key-" + attemptId), headers), JsonNode.class);
        return attemptId;
    }

    private static HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }
}
