package com.ielts.api.classroom;

import static org.assertj.core.api.Assertions.assertThat;

import com.ielts.contracts.ClassActor;
import com.ielts.contracts.ClassroomAccess;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;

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
class WorkspacePostgreSqlIntegrationTests {

    private static final UUID EXAM_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID VERSION_ID = UUID.fromString("20000000-0000-0000-0000-000000000003");
    private static final UUID OTHER_EXAM_ID = UUID.fromString("10000000-0000-0000-0000-000000000002");
    private static final UUID OTHER_VERSION_ID = UUID.fromString("20000000-0000-0000-0000-000000000004");

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ClassroomAccess classroomAccess;

    @Test
    @DisplayName("candidate owner, teacher collaborator and student get class-scoped capabilities only")
    void workspaceRolesAreClassScoped() {
        Account owner = candidate("owner");
        UUID classId = UUID.fromString(createWorkspaceClass(owner.token(), "Candidate-led IELTS").get("classId").stringValue());

        JsonNode teacherInvite = invite(owner.token(), classId, "Teacher");
        Account coTeacher = candidate("teacher-collaborator");
        JsonNode teacherClass = accept(coTeacher.token(), teacherInvite.get("token").stringValue()).getBody();
        assertThat(teacherClass.get("role").stringValue()).isEqualTo("Teacher");

        JsonNode studentInvite = invite(coTeacher.token(), classId, "Student");
        Account student = candidate("student");
        assertThat(accept(student.token(), studentInvite.get("token").stringValue()).getStatusCode()).isEqualTo(HttpStatus.OK);

        JsonNode studentDetails = get(student.token(), "/api/workspace/classes/" + classId);
        assertThat(studentDetails.get("role").stringValue()).isEqualTo("Student");
        assertThat(studentDetails.get("members")).isEmpty();

        assertThat(post(student.token(), "/api/workspace/classes/" + classId + "/invitations", Map.of("role", "Teacher"))
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(post(coTeacher.token(), "/api/workspace/classes/" + classId + "/invitations", Map.of("role", "Teacher"))
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(post(coTeacher.token(), "/api/workspace/classes/" + classId + "/invitations", Map.of("role", "Student"))
                .getStatusCode()).isEqualTo(HttpStatus.OK);

        JsonNode teacherDetails = get(coTeacher.token(), "/api/workspace/classes/" + classId);
        assertThat(teacherDetails.get("members")).hasSize(3);
        assertThat(post(student.token(), "/api/workspace/classes/" + classId + "/assignments",
                Map.of("examId", EXAM_ID.toString(), "examVersionId", VERSION_ID.toString()))
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("invites are authenticated, revocable, single-use, and cannot escalate an existing member")
    void invitationsAreExplicitAndDoNotEscalateExistingMembers() {
        Account owner = candidate("owner-invites");
        UUID classId = UUID.fromString(createWorkspaceClass(owner.token(), "Invite Rules").get("classId").stringValue());

        JsonNode studentInvite = invite(owner.token(), classId, "Student");
        assertThat(post(null, "/api/workspace/invitations/preview", Map.of("token", studentInvite.get("token").stringValue()))
                .getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        Account first = candidate("first-student");
        assertThat(accept(first.token(), studentInvite.get("token").stringValue()).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(accept(first.token(), studentInvite.get("token").stringValue()).getStatusCode()).isEqualTo(HttpStatus.OK);
        Account second = candidate("second-student");
        assertThat(accept(second.token(), studentInvite.get("token").stringValue()).getStatusCode()).isEqualTo(HttpStatus.GONE);

        JsonNode teacherInvite = invite(owner.token(), classId, "Teacher");
        JsonNode stillStudent = accept(first.token(), teacherInvite.get("token").stringValue()).getBody();
        assertThat(stillStudent.get("role").stringValue()).isEqualTo("Student");

        JsonNode revoked = invite(owner.token(), classId, "Student");
        UUID invitationId = UUID.fromString(revoked.get("invitationId").stringValue());
        assertThat(rest.exchange("/api/workspace/classes/" + classId + "/invitations/" + invitationId,
                HttpMethod.DELETE, new HttpEntity<>(bearer(owner.token())), JsonNode.class).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        Account late = candidate("late-student");
        assertThat(accept(late.token(), revoked.get("token").stringValue()).getStatusCode()).isEqualTo(HttpStatus.GONE);
    }

    @Test
    @DisplayName("candidate and staff UUID collision stays separated by actor kind")
    void typedActorsPreventUuidCollision() {
        Staff staff = staffTeacher();
        String email = "collision-" + UUID.randomUUID() + "@ielts.test";
        rest.postForEntity("/api/candidates/register", Map.of(
                "email", email, "displayName", "Collision", "password", "student-password-1"), JsonNode.class);
        jdbc.update("update candidate.candidates set id = ?::uuid where email = ?", staff.id().toString(), email.toUpperCase());
        Account candidate = candidateLogin(email);

        UUID candidateClass = UUID.fromString(createWorkspaceClass(candidate.token(), "Candidate Owns").get("classId").stringValue());
        UUID staffClass = UUID.fromString(createWorkspaceClass(staff.token(), "Staff Owns").get("classId").stringValue());

        assertThat(jdbc.queryForObject("select teacher_id from classroom.classes where id = ?::uuid", UUID.class,
                candidateClass.toString())).isNull();
        assertThat(jdbc.queryForObject("select teacher_id from classroom.classes where id = ?::uuid", UUID.class,
                staffClass.toString())).isEqualTo(staff.id());
        assertThat(status(staff.token(), "/api/workspace/classes/" + candidateClass)).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(status(candidate.token(), "/api/workspace/classes/" + staffClass)).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(get(candidate.token(), "/api/workspace/classes/" + candidateClass).get("role").stringValue()).isEqualTo("Owner");
        assertThat(get(staff.token(), "/api/workspace/classes/" + staffClass).get("role").stringValue()).isEqualTo("Owner");
    }



    @Test
    @DisplayName("legacy admin class details keep the roster student-only while workspace has typed members")
    void legacyDetailsKeepStudentOnlyRoster() {
        Staff staff = staffTeacher();
        JsonNode legacyClass = createAdminClass(staff.token(), "Legacy Roster");
        UUID classId = UUID.fromString(legacyClass.get("classId").stringValue());
        Account student = candidate("legacy-student");

        ResponseEntity<JsonNode> joined = post(student.token(), "/api/classes/join",
                Map.of("joinCode", legacyClass.get("joinCode").stringValue()));
        assertThat(joined.getStatusCode()).isEqualTo(HttpStatus.OK);

        JsonNode adminDetails = get(staff.token(), "/api/admin/classes/" + classId);
        assertThat(adminDetails.get("roster")).hasSize(1);
        assertThat(adminDetails.get("roster").get(0).get("candidateId").stringValue()).isEqualTo(student.id().toString());

        JsonNode workspaceDetails = get(staff.token(), "/api/workspace/classes/" + classId);
        assertThat(workspaceDetails.get("members")).hasSize(2);
        assertThat(valuesOf(workspaceDetails.get("members"), "role")).contains("Owner", "Student");
    }

    @Test
    @DisplayName("invitation acceptance is locked to one new member under concurrent use")
    void invitationAcceptIsSingleUseUnderRace() throws Exception {
        Account owner = candidate("race-owner");
        UUID classId = UUID.fromString(createWorkspaceClass(owner.token(), "Race Class").get("classId").stringValue());
        String token = invite(owner.token(), classId, "Student").get("token").stringValue();
        Account first = candidate("race-first");
        Account second = candidate("race-second");

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<HttpStatusCode> acceptFirst = () -> accept(first.token(), token).getStatusCode();
            Callable<HttpStatusCode> acceptSecond = () -> accept(second.token(), token).getStatusCode();
            List<Future<HttpStatusCode>> outcomes = pool.invokeAll(List.of(acceptFirst, acceptSecond));
            List<HttpStatusCode> statuses = outcomes.stream().map(WorkspacePostgreSqlIntegrationTests::join).toList();

            assertThat(statuses).containsExactlyInAnyOrder(HttpStatus.OK, HttpStatus.GONE);
            Integer students = jdbc.queryForObject("""
                    select count(*) from classroom.class_members
                    where class_id = ?::uuid and role = 'Student'
                    """, Integer.class, classId.toString());
            assertThat(students).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("archived classes and removed issuers fail closed for workspace mutations")
    void archivedClassesAndRemovedIssuersFailClosed() {
        Account owner = candidate("closed-owner");
        UUID classId = UUID.fromString(createWorkspaceClass(owner.token(), "Closed Class").get("classId").stringValue());
        Account teacher = candidate("closed-teacher");
        accept(teacher.token(), invite(owner.token(), classId, "Teacher").get("token").stringValue());
        JsonNode staleInvite = invite(teacher.token(), classId, "Student");

        assertThat(rest.exchange("/api/workspace/classes/" + classId + "/members/Candidate/" + teacher.id(),
                HttpMethod.DELETE, new HttpEntity<>(bearer(owner.token())), JsonNode.class).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        Account student = candidate("removed-issuer-student");
        assertThat(accept(student.token(), staleInvite.get("token").stringValue()).getStatusCode()).isEqualTo(HttpStatus.GONE);

        JsonNode openInvite = invite(owner.token(), classId, "Student");
        jdbc.update("update classroom.classes set is_archived = true where id = ?::uuid", classId.toString());

        assertThat(post(owner.token(), "/api/workspace/classes/" + classId + "/invitations", Map.of("role", "Student"))
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(post(owner.token(), "/api/workspace/classes/" + classId + "/assignments",
                Map.of("examId", EXAM_ID.toString(), "examVersionId", VERSION_ID.toString()))
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(rest.exchange("/api/workspace/classes/" + classId + "/members/Candidate/" + teacher.id() + "/role",
                HttpMethod.PUT, new HttpEntity<>(Map.of("role", "Student"), bearer(owner.token())), JsonNode.class)
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        Account late = candidate("archived-late");
        assertThat(accept(late.token(), openInvite.get("token").stringValue()).getStatusCode()).isEqualTo(HttpStatus.GONE);
        assertThat(status(owner.token(), "/api/workspace/classes/" + classId + "/results")).isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("reviewable attempts are the per-class student and assigned-version intersection")
    void reviewableAttemptsAreClassLocalIntersection() {
        Account owner = candidate("review-owner");
        Account student = candidate("review-student");
        UUID firstClass = UUID.fromString(createWorkspaceClass(owner.token(), "Review A").get("classId").stringValue());
        UUID secondClass = UUID.fromString(createWorkspaceClass(owner.token(), "Review B").get("classId").stringValue());
        accept(student.token(), invite(owner.token(), firstClass, "Student").get("token").stringValue());
        accept(student.token(), invite(owner.token(), secondClass, "Student").get("token").stringValue());

        UUID firstAttempt = UUID.randomUUID();
        UUID secondAttempt = UUID.randomUUID();
        insertAssignment(firstClass, EXAM_ID, VERSION_ID, owner.id());
        insertAssignment(secondClass, OTHER_EXAM_ID, OTHER_VERSION_ID, owner.id());
        insertAttempt(firstAttempt, student.id(), EXAM_ID, VERSION_ID);
        insertAttempt(secondAttempt, student.id(), OTHER_EXAM_ID, OTHER_VERSION_ID);

        ClassActor actor = new ClassActor("Candidate", owner.id(), false);
        assertThat(classroomAccess.reviewableAttempts(firstClass, actor)).containsExactly(firstAttempt);
        assertThat(classroomAccess.reviewableAttempts(secondClass, actor)).containsExactly(secondAttempt);
        assertThat(classroomAccess.reviewableAttempts(actor)).containsExactlyInAnyOrder(firstAttempt, secondAttempt);
    }

    private JsonNode createWorkspaceClass(String token, String name) {
        ResponseEntity<JsonNode> response = post(token, "/api/workspace/classes", Map.of("name", name));
        assertThat(response.getStatusCode()).as("create workspace class: %s", response.getBody()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }


    private JsonNode createAdminClass(String token, String name) {
        ResponseEntity<JsonNode> response = rest.exchange("/api/admin/classes", HttpMethod.POST,
                new HttpEntity<>(Map.of("name", name), bearer(token)), JsonNode.class);
        assertThat(response.getStatusCode()).as("create admin class: %s", response.getBody()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    private static List<String> valuesOf(JsonNode array, String field) {
        List<String> values = new java.util.ArrayList<>();
        array.forEach(item -> values.add(item.get(field).stringValue()));
        return values;
    }

    private JsonNode invite(String token, UUID classId, String role) {
        ResponseEntity<JsonNode> response = post(token, "/api/workspace/classes/" + classId + "/invitations", Map.of("role", role));
        assertThat(response.getStatusCode()).as("invite %s: %s", role, response.getBody()).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    private ResponseEntity<JsonNode> accept(String token, String inviteToken) {
        return post(token, "/api/workspace/invitations/accept", Map.of("token", inviteToken));
    }

    private JsonNode get(String token, String path) {
        ResponseEntity<JsonNode> response = rest.exchange(path, HttpMethod.GET, new HttpEntity<>(bearer(token)), JsonNode.class);
        assertThat(response.getStatusCode()).as("GET %s", path).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    private HttpStatus status(String token, String path) {
        return (HttpStatus) rest.exchange(path, HttpMethod.GET, new HttpEntity<>(bearer(token)), JsonNode.class).getStatusCode();
    }

    private ResponseEntity<JsonNode> post(String token, String path, Map<String, ?> body) {
        HttpHeaders headers = token == null ? new HttpHeaders() : bearer(token);
        return rest.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers), JsonNode.class);
    }


    private static HttpStatusCode join(Future<HttpStatusCode> outcome) {
        try {
            return outcome.get();
        } catch (Exception ex) {
            throw new AssertionError(ex);
        }
    }

    private void insertAssignment(UUID classId, UUID examId, UUID versionId, UUID ownerId) {
        jdbc.update("""
                insert into classroom.class_assignments
                    (class_id, exam_id, exam_version_id, assigned_at, assigned_by, assigned_by_kind)
                values (?::uuid, ?::uuid, ?::uuid, now(), ?::uuid, 'Candidate')
                """, classId.toString(), examId.toString(), versionId.toString(), ownerId.toString());
    }

    private void insertAttempt(UUID attemptId, UUID candidateId, UUID examId, UUID versionId) {
        jdbc.update("""
                insert into attempt.attempts
                    (id, candidate_name, exam_id, exam_version_id, content_hash, snapshot_json, status, section_type,
                     answers_json, review_flags_json, last_accepted_sequence, client_sequences_json, created_at, candidate_id)
                values (?::uuid, 'Student', ?::uuid, ?::uuid, 'hash', '{}'::jsonb, 'Created', 'Reading',
                        '{}'::jsonb, '{}'::jsonb, 0, '{}'::jsonb, now(), ?::uuid)
                """, attemptId.toString(), examId.toString(), versionId.toString(), candidateId.toString());
    }

    private Account candidate(String prefix) {
        String email = prefix + "-" + UUID.randomUUID() + "@ielts.test";
        rest.postForEntity("/api/candidates/register", Map.of(
                "email", email, "displayName", prefix, "password", "student-password-1"), JsonNode.class);
        return candidateLogin(email);
    }

    private Account candidateLogin(String email) {
        ResponseEntity<JsonNode> signedIn = rest.postForEntity("/api/candidates/auth/login",
                Map.of("email", email, "password", "student-password-1"), JsonNode.class);
        assertThat(signedIn.getStatusCode()).isEqualTo(HttpStatus.OK);
        String token = signedIn.getBody().get("token").stringValue();
        JsonNode me = get(token, "/api/candidates/me");
        return new Account(token, UUID.fromString(me.get("candidateId").stringValue()));
    }

    private Staff staffTeacher() {
        String head = signIn("head@ielts.test", "seed-staff-password");
        String email = "teacher-" + UUID.randomUUID() + "@ielts.test";
        ResponseEntity<JsonNode> created = rest.exchange("/api/admin/users", HttpMethod.POST,
                new HttpEntity<>(Map.of("email", email, "password", "teacher-password-1", "role", "Teacher"), bearer(head)),
                JsonNode.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        UUID id = UUID.fromString(created.getBody().get("user").get("id").stringValue());
        return new Staff(signIn(email, "teacher-password-1"), id);
    }

    private String signIn(String email, String password) {
        ResponseEntity<JsonNode> response = rest.postForEntity("/api/admin/auth/login",
                Map.of("email", email, "password", password), JsonNode.class);
        assertThat(response.getStatusCode()).as("sign in %s", email).isEqualTo(HttpStatus.OK);
        return response.getBody().get("token").stringValue();
    }

    private static HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }

    private record Account(String token, UUID id) {}
    private record Staff(String token, UUID id) {}
}
