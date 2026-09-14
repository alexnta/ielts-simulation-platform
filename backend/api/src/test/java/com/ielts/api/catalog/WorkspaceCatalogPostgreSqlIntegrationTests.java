package com.ielts.api.catalog;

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

/** Basic class-catalog contract: private drafts stay class-scoped and start only for members. */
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
class WorkspaceCatalogPostgreSqlIntegrationTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired
    private TestRestTemplate rest;

    @Test
    @DisplayName("a candidate owner imports a class-only draft, publishes it privately, and only members can start it")
    void classPaperImportPublishAndStartIsScoped() {
        String owner = registerAndSignIn("owner");
        JsonNode classroom = ok(rest.exchange("/api/workspace/classes", HttpMethod.POST,
                new HttpEntity<>(Map.of("name", "Speaking Practice"), bearer(owner)), JsonNode.class));
        UUID classId = UUID.fromString(classroom.get("classId").stringValue());

        JsonNode imported = created(rest.exchange("/api/workspace/classes/" + classId + "/papers/imports",
                HttpMethod.POST, new HttpEntity<>(Map.of(
                        "name", "Private speaking set",
                        "sourceJson", speakingSource("SHARED-SOURCE-ID")), bearer(owner)), JsonNode.class));
        UUID examId = UUID.fromString(imported.get("examId").stringValue());
        UUID versionId = UUID.fromString(imported.get("examVersionId").stringValue());
        String classCode = imported.get("code").stringValue();

        ResponseEntity<JsonNode> globalOverwrite = rest.exchange("/api/admin/catalog/imports", HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "examCode", classCode,
                        "examName", "Global overwrite attempt",
                        "sourceJson", speakingSource("GLOBAL-OVERWRITE")), bearer(signInAdmin())), JsonNode.class);
        assertThat(globalOverwrite.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        JsonNode list = ok(rest.exchange("/api/workspace/classes/" + classId + "/papers", HttpMethod.GET,
                new HttpEntity<>(bearer(owner)), JsonNode.class));
        JsonNode paper = list.get("papers").get(0);
        assertThat(paper.get("examId").stringValue()).isEqualTo(examId.toString());
        assertThat(paper.get("visibility").stringValue()).isEqualTo("Class");
        assertThat(paper.get("sections").get(0).get("type").stringValue()).isEqualTo("Speaking");
        assertThat(paper.get("sections").get(0).get("questionCount").asInt()).isEqualTo(2);

        JsonNode source = ok(rest.exchange("/api/workspace/classes/" + classId + "/papers/" + examId
                        + "/versions/" + versionId + "/source", HttpMethod.GET,
                new HttpEntity<>(bearer(owner)), JsonNode.class));
        assertThat(source.get("revision").stringValue()).hasSize(64);
        assertThat(source.get("sourceJson").stringValue()).contains("class:" + classId);

        ResponseEntity<JsonNode> missingRevision = rest.exchange("/api/workspace/classes/" + classId + "/papers/"
                        + examId + "/versions/" + versionId + "/source", HttpMethod.PUT,
                new HttpEntity<>(Map.of("sourceJson", source.get("sourceJson").stringValue()), bearer(owner)),
                JsonNode.class);
        assertThat(missingRevision.getStatusCode()).isEqualTo(HttpStatus.PRECONDITION_REQUIRED);

        String editedSource = source.get("sourceJson").stringValue().replace("Answer aloud.", "Speak clearly.");
        JsonNode saved = ok(rest.exchange("/api/workspace/classes/" + classId + "/papers/" + examId
                        + "/versions/" + versionId + "/source", HttpMethod.PUT,
                new HttpEntity<>(Map.of(
                        "sourceJson", editedSource,
                        "expectedRevision", source.get("revision").stringValue()), bearer(owner)), JsonNode.class));
        assertThat(saved.get("revision").stringValue()).hasSize(64);
        assertThat(saved.get("revision").stringValue()).isNotEqualTo(source.get("revision").stringValue());

        ResponseEntity<JsonNode> staleRevision = rest.exchange("/api/workspace/classes/" + classId + "/papers/"
                        + examId + "/versions/" + versionId + "/source", HttpMethod.PUT,
                new HttpEntity<>(Map.of(
                        "sourceJson", source.get("sourceJson").stringValue(),
                        "expectedRevision", source.get("revision").stringValue()), bearer(owner)), JsonNode.class);
        assertThat(staleRevision.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);

        JsonNode savedAgain = ok(rest.exchange("/api/workspace/classes/" + classId + "/papers/" + examId
                        + "/versions/" + versionId + "/source", HttpMethod.PUT,
                new HttpEntity<>(Map.of(
                        "sourceJson", editedSource.replace("Speak clearly.", "Speak naturally."),
                        "expectedRevision", saved.get("revision").stringValue()), bearer(owner)), JsonNode.class));
        JsonNode reread = ok(rest.exchange("/api/workspace/classes/" + classId + "/papers/" + examId
                        + "/versions/" + versionId + "/source", HttpMethod.GET,
                new HttpEntity<>(bearer(owner)), JsonNode.class));
        assertThat(reread.get("revision").stringValue()).isEqualTo(savedAgain.get("revision").stringValue());

        JsonNode published = ok(rest.exchange("/api/workspace/classes/" + classId + "/papers/" + examId
                        + "/versions/" + versionId + "/publish-private", HttpMethod.POST,
                new HttpEntity<>(Map.of(), bearer(owner)), JsonNode.class));
        assertThat(published.get("outcome").stringValue()).isEqualTo("Published");

        JsonNode publicCatalog = rest.getForObject("/api/catalog/exams", JsonNode.class);
        publicCatalog.forEach(item -> assertThat(item.get("examId").stringValue()).isNotEqualTo(examId.toString()));

        ResponseEntity<JsonNode> anonymousStart = rest.exchange("/api/attempts", HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "examId", examId.toString(),
                        "examVersionId", versionId.toString(),
                        "candidateName", "Anon",
                        "sectionType", "Speaking")), JsonNode.class);
        assertThat(anonymousStart.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        JsonNode started = ok(rest.exchange("/api/attempts", HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "examId", examId.toString(),
                        "examVersionId", versionId.toString(),
                        "candidateName", "Owner",
                        "sectionType", "Speaking"), bearer(owner)), JsonNode.class));
        assertThat(started.get("examVersionId").stringValue()).isEqualTo(versionId.toString());
    }


    @Test
    @DisplayName("students do not see class drafts but see the same paper after private publish")
    void studentsOnlySeePublishedClassPapers() {
        String owner = registerAndSignIn("owner-draft");
        UUID classId = UUID.fromString(ok(rest.exchange("/api/workspace/classes", HttpMethod.POST,
                new HttpEntity<>(Map.of("name", "Draft Visibility"), bearer(owner)), JsonNode.class))
                .get("classId").stringValue());
        String token = ok(rest.exchange("/api/workspace/classes/" + classId + "/invitations", HttpMethod.POST,
                new HttpEntity<>(Map.of("role", "Student"), bearer(owner)), JsonNode.class))
                .get("token").stringValue();
        String student = registerAndSignIn("student-draft");
        ok(rest.exchange("/api/workspace/invitations/accept", HttpMethod.POST,
                new HttpEntity<>(Map.of("token", token), bearer(student)), JsonNode.class));

        JsonNode imported = created(rest.exchange("/api/workspace/classes/" + classId + "/papers/imports",
                HttpMethod.POST, new HttpEntity<>(Map.of(
                        "name", "Hidden draft",
                        "sourceJson", speakingSource("DRAFT-HIDDEN")), bearer(owner)), JsonNode.class));
        UUID examId = UUID.fromString(imported.get("examId").stringValue());
        UUID versionId = UUID.fromString(imported.get("examVersionId").stringValue());

        JsonNode before = ok(rest.exchange("/api/workspace/classes/" + classId + "/papers", HttpMethod.GET,
                new HttpEntity<>(bearer(student)), JsonNode.class));
        assertThat(before.get("papers")).isEmpty();

        ok(rest.exchange("/api/workspace/classes/" + classId + "/papers/" + examId + "/versions/" + versionId
                        + "/publish-private", HttpMethod.POST,
                new HttpEntity<>(Map.of(), bearer(owner)), JsonNode.class));

        JsonNode after = ok(rest.exchange("/api/workspace/classes/" + classId + "/papers", HttpMethod.GET,
                new HttpEntity<>(bearer(student)), JsonNode.class));
        assertThat(after.get("papers")).hasSize(1);
        assertThat(after.get("papers").get(0).get("examVersionId").stringValue()).isEqualTo(versionId.toString());
    }

    @Test
    @DisplayName("copying public source creates an independent class draft and strips objective answers")
    void publicCopyStripsAnswersIntoIndependentClassDraft() {
        String admin = signInAdmin();
        JsonNode publicImport = created(rest.exchange("/api/admin/catalog/imports", HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "examCode", "PUBLIC-COPY-" + UUID.randomUUID().toString().substring(0, 8),
                        "examName", "Public copy source",
                        "sourceJson", readingSource("PUBLIC-COPY-SOURCE")), bearer(admin)), JsonNode.class));
        UUID publicExamId = UUID.fromString(publicImport.get("examId").stringValue());
        UUID publicVersionId = UUID.fromString(publicImport.get("examVersionId").stringValue());
        ok(rest.exchange("/api/admin/catalog/exams/" + publicExamId + "/versions/" + publicVersionId + "/publish",
                HttpMethod.POST, new HttpEntity<>(Map.of(), bearer(admin)), JsonNode.class));

        String owner = registerAndSignIn("copy-owner");
        UUID classId = UUID.fromString(ok(rest.exchange("/api/workspace/classes", HttpMethod.POST,
                new HttpEntity<>(Map.of("name", "Copy Class"), bearer(owner)), JsonNode.class))
                .get("classId").stringValue());
        JsonNode copy = created(rest.exchange("/api/workspace/classes/" + classId + "/papers/" + publicExamId
                        + "/versions/" + publicVersionId + "/copy", HttpMethod.POST,
                new HttpEntity<>(Map.of(), bearer(owner)), JsonNode.class));
        UUID classExamId = UUID.fromString(copy.get("examId").stringValue());
        UUID classVersionId = UUID.fromString(copy.get("examVersionId").stringValue());
        assertThat(classExamId).isNotEqualTo(publicExamId);

        JsonNode source = ok(rest.exchange("/api/workspace/classes/" + classId + "/papers/" + classExamId
                        + "/versions/" + classVersionId + "/source", HttpMethod.GET,
                new HttpEntity<>(bearer(owner)), JsonNode.class));
        JsonNode copiedSource = parseJson(source.get("sourceJson").stringValue());
        assertThat(valuesOf(copiedSource, "question_type")).contains("short-answer");
        assertThat(valuesOf(copiedSource, "text")).contains("What kind of passage is this?");
        assertThat(hasProperty(copiedSource, "answer")).isFalse();
        assertThat(hasProperty(copiedSource, "accepted_answers")).isFalse();
        assertThat(hasProperty(copiedSource, "is_correct")).isFalse();

        ResponseEntity<JsonNode> publish = rest.exchange("/api/workspace/classes/" + classId + "/papers/" + classExamId
                        + "/versions/" + classVersionId + "/publish-private", HttpMethod.POST,
                new HttpEntity<>(Map.of(), bearer(owner)), JsonNode.class);
        assertThat(publish.getStatusCode().value()).isEqualTo(422);
    }

    @Test
    @DisplayName("public approval exposes a published class paper publicly but freezes class editing")
    void publicApprovalKeepsProvenanceAndFreezesClassEditing() {
        String owner = registerAndSignIn("approval-owner");
        UUID classId = UUID.fromString(ok(rest.exchange("/api/workspace/classes", HttpMethod.POST,
                new HttpEntity<>(Map.of("name", "Approval Class"), bearer(owner)), JsonNode.class))
                .get("classId").stringValue());
        JsonNode imported = created(rest.exchange("/api/workspace/classes/" + classId + "/papers/imports",
                HttpMethod.POST, new HttpEntity<>(Map.of(
                        "name", "Approval speaking",
                        "sourceJson", speakingSource("APPROVAL-SOURCE")), bearer(owner)), JsonNode.class));
        UUID examId = UUID.fromString(imported.get("examId").stringValue());
        UUID versionId = UUID.fromString(imported.get("examVersionId").stringValue());
        ok(rest.exchange("/api/workspace/classes/" + classId + "/papers/" + examId + "/versions/" + versionId
                        + "/publish-private", HttpMethod.POST,
                new HttpEntity<>(Map.of(), bearer(owner)), JsonNode.class));
        ok(rest.exchange("/api/workspace/classes/" + classId + "/papers/" + examId + "/versions/" + versionId
                        + "/request-public", HttpMethod.POST,
                new HttpEntity<>(Map.of(), bearer(owner)), JsonNode.class));

        String admin = signInAdmin();
        JsonNode requests = ok(rest.exchange("/api/admin/catalog/publication-requests", HttpMethod.GET,
                new HttpEntity<>(bearer(admin)), JsonNode.class));
        assertThat(valuesOf(requests.get("requests"), "examId")).contains(examId.toString());
        ok(rest.exchange("/api/admin/catalog/publication-requests/" + examId + "/approve", HttpMethod.POST,
                new HttpEntity<>(Map.of(), bearer(admin)), JsonNode.class));

        JsonNode publicCatalog = rest.getForObject("/api/catalog/exams", JsonNode.class);
        assertThat(valuesOf(publicCatalog, "examId")).contains(examId.toString());
        JsonNode classPapers = ok(rest.exchange("/api/workspace/classes/" + classId + "/papers", HttpMethod.GET,
                new HttpEntity<>(bearer(owner)), JsonNode.class));
        assertThat(valuesOf(classPapers, "examId")).contains(examId.toString());
        assertThat(valuesOf(classPapers, "visibility")).contains("Public");

        assertThat(rest.exchange("/api/workspace/classes/" + classId + "/papers/" + examId + "/versions/"
                        + versionId + "/source", HttpMethod.GET, new HttpEntity<>(bearer(owner)), JsonNode.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("rejected mixed answer-key edits do not persist earlier valid rows")
    void rejectedAnswerKeyUpdateIsAtomic() {
        String admin = signInAdmin();
        String code = "ATOMIC-KEY-" + UUID.randomUUID().toString().substring(0, 8);
        JsonNode imported = created(rest.exchange("/api/admin/catalog/imports", HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "examCode", code,
                        "examName", "Atomic key source",
                        "sourceJson", readingSource(code)), bearer(admin)), JsonNode.class));
        UUID examId = UUID.fromString(imported.get("examId").stringValue());
        UUID versionId = UUID.fromString(imported.get("examVersionId").stringValue());
        JsonNode question = firstQuestion(ok(rest.exchange("/api/admin/catalog/exams/" + examId
                        + "/versions/" + versionId, HttpMethod.GET,
                new HttpEntity<>(bearer(admin)), JsonNode.class)));
        UUID questionId = UUID.fromString(question.get("id").stringValue());
        assertThat(question.get("acceptedAnswers").get(0).stringValue()).isEqualTo("short");

        ResponseEntity<JsonNode> rejected = rest.exchange("/api/admin/catalog/exams/" + examId
                        + "/versions/" + versionId + "/answer-keys", HttpMethod.PUT,
                new HttpEntity<>(Map.of("answers", List.of(
                        Map.of("questionId", questionId.toString(), "acceptedAnswers", List.of("changed")),
                        Map.of("questionId", UUID.randomUUID().toString(), "acceptedAnswers", List.of("irrelevant")))),
                        bearer(admin)), JsonNode.class);
        assertThat(rejected.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(rejected.getBody().get("outcome").stringValue()).isEqualTo("Rejected");

        JsonNode after = firstQuestion(ok(rest.exchange("/api/admin/catalog/exams/" + examId
                        + "/versions/" + versionId, HttpMethod.GET,
                new HttpEntity<>(bearer(admin)), JsonNode.class)));
        assertThat(after.get("acceptedAnswers").get(0).stringValue()).isEqualTo("short");
    }

    private String signInAdmin() {
        ResponseEntity<JsonNode> response = rest.postForEntity("/api/admin/auth/login",
                Map.of("email", "head@ielts.test", "password", "seed-staff-password"), JsonNode.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody().get("token").stringValue();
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

    private static JsonNode firstQuestion(JsonNode version) {
        return version.get("sections").get(0).get("parts").get(0)
                .get("questionGroups").get(0).get("questions").get(0);
    }

    private static JsonNode parseJson(String sourceJson) {
        try {
            return tools.jackson.databind.json.JsonMapper.builder().build().readTree(sourceJson);
        } catch (tools.jackson.core.JacksonException exception) {
            throw new AssertionError("Expected valid JSON source.", exception);
        }
    }

    private static boolean hasProperty(JsonNode node, String property) {
        if (node == null) {
            return false;
        }
        if (node.isObject()) {
            if (node.get(property) != null) {
                return true;
            }
            return node.propertyStream().anyMatch(entry -> hasProperty(entry.getValue(), property));
        }
        if (node.isArray()) {
            for (JsonNode item : node) {
                if (hasProperty(item, property)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static List<String> valuesOf(JsonNode node, String property) {
        List<String> values = new ArrayList<>();
        collectValues(node, property, values);
        return values;
    }

    private static void collectValues(JsonNode node, String property, List<String> values) {
        if (node == null) {
            return;
        }
        if (node.isObject()) {
            JsonNode value = node.get(property);
            if (value != null && value.isString()) {
                values.add(value.stringValue());
            }
            node.propertyStream().forEach(entry -> collectValues(entry.getValue(), property, values));
        } else if (node.isArray()) {
            node.forEach(item -> collectValues(item, property, values));
        }
    }

    private static String readingSource(String examId) {
        return """
                {
                  "id": "%s",
                  "title": "Reading source",
                  "passages": [{
                    "id": "passage-one",
                    "passage_number": 1,
                    "title": "A short passage",
                    "content": "A short passage for practice.",
                    "question_groups": [{
                      "id": "group-one",
                      "group_order": 1,
                      "question_type": "short-answer",
                      "instructions": "Answer the question.",
                      "questions": [{
                        "id": "question-one",
                        "question_order": 1,
                        "text": "What kind of passage is this?",
                        "answer": "short"
                      }]
                    }]
                  }]
                }
                """.formatted(examId)
                .replace("passage-one", examId + "-passage-one")
                .replace("group-one", examId + "-group-one")
                .replace("question-one", examId + "-question-one");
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
