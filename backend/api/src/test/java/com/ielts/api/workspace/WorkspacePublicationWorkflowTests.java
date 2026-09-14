package com.ielts.api.workspace;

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

/** Public-library moderation remains an explicit Admin-only workflow. */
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
class WorkspacePublicationWorkflowTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired
    private TestRestTemplate rest;

    @Test
    @DisplayName("public approval is separate from class publication and cannot be self-approved")
    void publicModerationIsAdminOnlyAndPreservesClassProvenance() {
        String owner = registerAndSignIn("publisher");
        JsonNode classroom = ok(rest.exchange("/api/workspace/classes", HttpMethod.POST,
                new HttpEntity<>(Map.of("name", "Publishing class"), bearer(owner)), JsonNode.class));
        String classId = classroom.get("classId").stringValue();
        JsonNode draft = created(rest.exchange("/api/workspace/classes/" + classId + "/papers/imports",
                HttpMethod.POST, new HttpEntity<>(Map.of("name", "Moderated speaking paper",
                "sourceJson", speakingSource("moderated")), bearer(owner)), JsonNode.class));
        String examId = draft.get("examId").stringValue();
        String versionId = draft.get("examVersionId").stringValue();
        String paper = "/api/workspace/classes/" + classId + "/papers/" + examId + "/versions/" + versionId;
        String publicVersion = "/api/catalog/exams/" + examId + "/versions/" + versionId;
        String moderation = "/api/admin/catalog/publication-requests";
        assertThat(post(owner, paper + "/request-public").getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        ok(post(owner, paper + "/publish-private"));
        ok(post(owner, paper + "/request-public"));
        assertThat(rest.getForEntity(publicVersion, JsonNode.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(post(owner, moderation + "/" + examId + "/approve").getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(rest.exchange(moderation, HttpMethod.GET, new HttpEntity<>(bearer(owner)), JsonNode.class)
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        String admin = ok(rest.postForEntity("/api/admin/auth/login",
                Map.of("email", "head@ielts.test", "password", "seed-staff-password"), JsonNode.class))
                .get("token").stringValue();
        JsonNode pending = ok(rest.exchange(moderation, HttpMethod.GET, new HttpEntity<>(bearer(admin)), JsonNode.class));
        assertThat(pending.get("requests").get(0).get("examId").stringValue()).isEqualTo(examId);
        ok(post(admin, moderation + "/" + examId + "/reject"));
        assertThat(rest.getForEntity(publicVersion, JsonNode.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        ok(post(owner, paper + "/request-public"));
        ok(post(admin, moderation + "/" + examId + "/approve"));
        JsonNode publicPaper = ok(rest.getForEntity(publicVersion, JsonNode.class));
        assertThat(publicPaper.get("visibility").stringValue()).isEqualTo("Public");
        assertThat(publicPaper.toString()).doesNotContain("answerKeyJson", "acceptedAnswers");
        JsonNode ownPapers = ok(rest.exchange("/api/workspace/classes/" + classId + "/papers", HttpMethod.GET,
                new HttpEntity<>(bearer(owner)), JsonNode.class)).get("papers");
        assertThat(ownPapers.get(0).get("owningClassId").stringValue()).isEqualTo(classId);
        assertThat(ownPapers.get(0).get("publicRequestState").stringValue()).isEqualTo("Approved");
        assertThat(rest.exchange(paper + "/source", HttpMethod.GET, new HttpEntity<>(bearer(owner)), JsonNode.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    private ResponseEntity<JsonNode> post(String token, String path) {
        return rest.exchange(path, HttpMethod.POST, new HttpEntity<>(Map.of(), bearer(token)), JsonNode.class);
    }

    private String registerAndSignIn(String prefix) {
        String email = prefix + "-" + UUID.randomUUID() + "@ielts.test";
        rest.postForEntity("/api/candidates/register", Map.of(
                "email", email, "displayName", "Candidate Owner", "password", "student-password-1"), JsonNode.class);
        ResponseEntity<JsonNode> signedIn = rest.postForEntity("/api/candidates/auth/login",
                Map.of("email", email, "password", "student-password-1"), JsonNode.class);
        assertThat(signedIn.getStatusCode()).isEqualTo(HttpStatus.OK);
        return signedIn.getBody().get("token").stringValue();
    }

    private static JsonNode ok(ResponseEntity<JsonNode> response) {
        assertThat(response.getStatusCode()).as(String.valueOf(response.getBody())).isEqualTo(HttpStatus.OK);
        return response.getBody();
    }

    private static JsonNode created(ResponseEntity<JsonNode> response) {
        assertThat(response.getStatusCode()).as(String.valueOf(response.getBody())).isEqualTo(HttpStatus.CREATED);
        return response.getBody();
    }

    private static HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }

    private static String speakingSource(String examId) {
        return """
                {
                  "id": "%s",
                  "title": "Class speaking set",
                  "sections": [{
                    "type": "Speaking",
                    "duration_seconds": 900,
                    "parts": [{
                      "id": "part-one",
                      "part_number": 1,
                      "title": "Part 1",
                      "guidance": "Answer aloud.",
                      "prompts": ["Where do you live?", "What do you study?"]
                    }]
                  }]
                }
                """.formatted(examId);
    }
}
