package com.ielts.api.candidate;

import static org.assertj.core.api.Assertions.assertThat;

import com.ielts.security.PasswordHasher;
import java.util.List;
import java.util.Locale;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;

/**
 * Candidate accounts, and the line between a candidate and a member of staff.
 * The two populations have separate tables, separate signing keys and separate
 * token audiences, and these check that none of that can be crossed.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
        "ielts.admin.jwt.secret-key=integration-test-admin-jwt-secret-key-32ch",
        "ielts.candidate.jwt.secret-key=integration-test-candidate-jwt-secret-32ch",
        // Switches Google sign-in on so the endpoint can be exercised. No test
        // here holds a token Google actually signed, which is the point: these
        // pin that anything else is refused.
        "ielts.candidate.google.client-id=integration-test.apps.googleusercontent.com",
        "ielts.admin.seed.email=staff@ielts.test",
        "ielts.admin.seed.password=seed-staff-password",
        "ielts.rate-limiting.public-api-permit-limit=10000",
        "ielts.rate-limiting.admin-login-permit-limit=1000",
        // Registering and signing in are rate limited tightly in production; this
        // class does both dozens of times from one address.
        "ielts.rate-limiting.sign-in-permit-limit=1000",
        "spring.data.redis.host=127.0.0.1",
        "spring.data.redis.port=1"
})
class CandidateAccountPostgreSqlIntegrationTests {

    private static final UUID EXAM_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID VERSION_ID = UUID.fromString("20000000-0000-0000-0000-000000000003");

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("registers, signs in, and answers for the account that signed in")
    void registersAndSignsIn() {
        String email = unique("register");
        ResponseEntity<JsonNode> registered = register(email, "Nguyen Van A", "candidate-password-1");

        assertThat(registered.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(registered.getBody().get("candidate").get("displayName").stringValue()).isEqualTo("Nguyen Van A");
        // Read back as it was typed. The upper-cased form is the matching key and
        // stays behind the repository; showing it was how every address in the
        // console and the account panel ended up in capitals.
        assertThat(registered.getBody().get("candidate").get("email").stringValue()).isEqualTo(email);

        // Matching is still case-insensitive: the same account signs in with the
        // address in capitals.
        String token = signIn(email.toUpperCase(), "candidate-password-1");
        JsonNode me = rest.exchange("/api/candidates/me", HttpMethod.GET,
                new HttpEntity<>(bearer(token)), JsonNode.class).getBody();
        assertThat(me.get("displayName").stringValue()).isEqualTo("Nguyen Van A");
    }

    @Test
    @DisplayName("never says which of the three reasons a sign-in failed")
    void givesNothingAwayOnAFailedSignIn() {
        String email = unique("wrong");
        register(email, "Candidate", "candidate-password-1");

        ResponseEntity<JsonNode> wrongPassword = rest.postForEntity("/api/candidates/auth/login",
                Map.of("email", email, "password", "candidate-password-2"), JsonNode.class);
        ResponseEntity<JsonNode> noSuchAccount = rest.postForEntity("/api/candidates/auth/login",
                Map.of("email", unique("nobody"), "password", "candidate-password-1"), JsonNode.class);

        assertThat(wrongPassword.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(noSuchAccount.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(wrongPassword.getBody().get("error").stringValue())
                .isEqualTo(noSuchAccount.getBody().get("error").stringValue())
                .isEqualTo("Invalid email or password.");
    }

    @Test
    @DisplayName("refuses a second account on the same email")
    void refusesADuplicateEmail() {
        String email = unique("duplicate");
        register(email, "First", "candidate-password-1");

        ResponseEntity<JsonNode> second = register(email.toUpperCase(), "Second", "candidate-password-2");

        assertThat(second.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    @DisplayName("a candidate token opens nothing in the admin console")
    void aCandidateTokenIsNotStaff() {
        String email = unique("not-staff");
        register(email, "Candidate", "candidate-password-1");
        String token = signIn(email, "candidate-password-1");

        // Forbidden rather than unauthorised, and that is the accurate answer: the
        // token identifies a real person, they are simply not staff. An anonymous
        // request to the same endpoints still gets 401.
        for (String path : List.of("/api/admin/users", "/api/admin/catalog/exams", "/api/admin/marking/writing")) {
            ResponseEntity<JsonNode> denied = rest.exchange(path, HttpMethod.GET,
                    new HttpEntity<>(bearer(token)), JsonNode.class);
            assertThat(denied.getStatusCode())
                    .as("candidate token against %s", path)
                    .isEqualTo(HttpStatus.FORBIDDEN);

            ResponseEntity<JsonNode> anonymous = rest.getForEntity(path, JsonNode.class);
            assertThat(anonymous.getStatusCode())
                    .as("no token against %s", path)
                    .isEqualTo(HttpStatus.UNAUTHORIZED);
        }
    }

    @Test
    @DisplayName("a staff token is not a candidate either")
    void aStaffTokenIsNotACandidate() {
        JsonNode login = rest.postForEntity("/api/admin/auth/login",
                Map.of("email", "staff@ielts.test", "password", "seed-staff-password"), JsonNode.class).getBody();
        String staffToken = login.get("token").stringValue();

        assertThat(rest.exchange("/api/candidates/me", HttpMethod.GET,
                new HttpEntity<>(bearer(staffToken)), JsonNode.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(rest.exchange("/api/attempts/mine", HttpMethod.GET,
                new HttpEntity<>(bearer(staffToken)), JsonNode.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("changing the password signs out the tokens already issued")
    void changingThePasswordSignsOutExistingTokens() {
        String email = unique("rotate");
        register(email, "Candidate", "candidate-password-1");
        String token = signIn(email, "candidate-password-1");

        ResponseEntity<JsonNode> changed = rest.exchange("/api/candidates/me/password", HttpMethod.PUT,
                new HttpEntity<>(Map.of("currentPassword", "candidate-password-1",
                        "newPassword", "candidate-password-2"), bearer(token)), JsonNode.class);
        assertThat(changed.getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(rest.exchange("/api/candidates/me", HttpMethod.GET,
                new HttpEntity<>(bearer(token)), JsonNode.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(signIn(email, "candidate-password-2")).isNotBlank();
    }

    @Test
    @DisplayName("keeps a signed-in candidate's attempts, and shows nobody else's")
    void keepsAHistoryPerCandidate() {
        String mine = unique("mine");
        String theirs = unique("theirs");
        register(mine, "Mine", "candidate-password-1");
        register(theirs, "Theirs", "candidate-password-1");
        String myToken = signIn(mine, "candidate-password-1");
        String theirToken = signIn(theirs, "candidate-password-1");

        UUID myAttempt = startAttempt(myToken);
        startAttempt(theirToken);

        JsonNode myHistory = rest.exchange("/api/attempts/mine", HttpMethod.GET,
                new HttpEntity<>(bearer(myToken)), JsonNode.class).getBody();

        assertThat(myHistory.get("attempts").size()).isEqualTo(1);
        assertThat(myHistory.get("attempts").get(0).get("attemptId").stringValue())
                .isEqualTo(myAttempt.toString());
        assertThat(myHistory.get("attempts").get(0).get("sectionType").stringValue()).isEqualTo("Reading");
    }

    @Test
    @DisplayName("an attempt sat without an account still works, and is in nobody's history")
    void anAnonymousAttemptStillWorks() {
        JsonNode created = rest.postForEntity("/api/attempts", Map.of(
                "examId", EXAM_ID.toString(),
                "examVersionId", VERSION_ID.toString(),
                "candidateName", "Walk-in",
                "sectionType", "Reading"), JsonNode.class).getBody();

        assertThat(created.get("attemptId")).isNotNull();
        assertThat(created.get("status").stringValue()).isEqualTo("Created");

        String email = unique("anon");
        register(email, "Candidate", "candidate-password-1");
        JsonNode history = rest.exchange("/api/attempts/mine", HttpMethod.GET,
                new HttpEntity<>(bearer(signIn(email, "candidate-password-1"))), JsonNode.class).getBody();
        assertThat(history.get("attempts")).isEmpty();
    }

    @Test
    @DisplayName("an attempt that belongs to someone is not another candidate's to read or end")
    void refusesAnotherCandidatesAttempt() {
        String owner = unique("owner");
        String stranger = unique("stranger");
        register(owner, "Owner", "candidate-password-1");
        register(stranger, "Stranger", "candidate-password-1");
        String ownerToken = signIn(owner, "candidate-password-1");
        String strangerToken = signIn(stranger, "candidate-password-1");
        UUID attemptId = startAttempt(ownerToken);

        // Not-found rather than forbidden: a caller must not be able to tell an id
        // that does not exist from one that belongs to somebody else.
        assertThat(rest.exchange("/api/attempts/" + attemptId, HttpMethod.GET,
                new HttpEntity<>(bearer(strangerToken)), JsonNode.class).getStatusCode())
                .as("reading another candidate's paper")
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(rest.getForEntity("/api/attempts/" + attemptId, JsonNode.class).getStatusCode())
                .as("reading it with no token at all")
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(rest.exchange("/api/attempts/" + attemptId + "/start", HttpMethod.POST,
                new HttpEntity<>(Map.of(), bearer(strangerToken)), JsonNode.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(rest.exchange("/api/attempts/" + attemptId + "/answers/batch", HttpMethod.POST,
                new HttpEntity<>(Map.of("clientInstanceId", "stranger", "sequence", 1,
                        "answerMutations", List.of(), "reviewMutations", List.of()),
                        bearer(strangerToken)), JsonNode.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        // The one that cannot be undone: ending someone else's test for them.
        assertThat(rest.exchange("/api/attempts/" + attemptId + "/submit", HttpMethod.POST,
                new HttpEntity<>(Map.of("idempotencyKey", "not-mine"), bearer(strangerToken)), JsonNode.class)
                .getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(rest.exchange("/api/reports/attempts/" + attemptId, HttpMethod.GET,
                new HttpEntity<>(bearer(strangerToken)), JsonNode.class).getStatusCode())
                .as("and their result is theirs too")
                .isEqualTo(HttpStatus.NOT_FOUND);

        assertThat(rest.exchange("/api/attempts/" + attemptId, HttpMethod.GET,
                new HttpEntity<>(bearer(ownerToken)), JsonNode.class).getStatusCode())
                .as("the candidate it belongs to is unaffected")
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("an attempt sat without an account stays open to whoever holds its id")
    void leavesAnAnonymousAttemptOpen() {
        JsonNode created = rest.postForEntity("/api/attempts", Map.of(
                "examId", EXAM_ID.toString(),
                "examVersionId", VERSION_ID.toString(),
                "sectionType", "Reading"), JsonNode.class).getBody();
        String attemptId = created.get("attemptId").stringValue();

        // Nobody signed in for it, so its id is the only thing the candidate has —
        // and a walk-in must keep working exactly as before.
        assertThat(rest.getForEntity("/api/attempts/" + attemptId, JsonNode.class).getStatusCode())
                .isEqualTo(HttpStatus.OK);

        String email = unique("holder");
        register(email, "Candidate", "candidate-password-1");
        assertThat(rest.exchange("/api/attempts/" + attemptId, HttpMethod.GET,
                new HttpEntity<>(bearer(signIn(email, "candidate-password-1"))), JsonNode.class).getStatusCode())
                .as("signing in does not close an attempt that was never anyone's")
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("refuses a password too short to be worth hashing")
    void refusesAShortPassword() {
        ResponseEntity<JsonNode> response = register(unique("short"), "Candidate", "short");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().get("error").stringValue())
                .isEqualTo("Password must be between 10 and 128 characters.");
    }

    @Test
    @DisplayName("tells the SPA which sign-in methods are configured, and never a secret")
    void reportsConfiguredSignInMethods() {
        JsonNode providers = rest.getForEntity("/api/candidates/auth/providers", JsonNode.class).getBody();

        assertThat(providers.get("googleEnabled").asBoolean()).isTrue();
        assertThat(providers.get("googleClientId").stringValue())
                .isEqualTo("integration-test.apps.googleusercontent.com");
        // A client id identifies the application; it authorises nothing. Anything
        // that would authorise something must never appear here.
        assertThat(providers.toString()).doesNotContain("secret").doesNotContain("clientSecret");
    }

    @Test
    @DisplayName("refuses a Google credential it cannot verify, and signs nobody in")
    void refusesAnUnverifiableGoogleCredential() {
        // Shaped like a JWT, signed by nobody Google knows. The unsigned variant
        // is the classic attack: a token whose signature is simply left off.
        String unsigned = "eyJhbGciOiJub25lIiwia2lkIjoiZmFrZSJ9"
                + ".eyJpc3MiOiJodHRwczovL2FjY291bnRzLmdvb2dsZS5jb20iLCJhdWQiOiJpbnRlZ3JhdGlvbi10ZXN0LmFwcHMuZ29"
                + "vZ2xldXNlcmNvbnRlbnQuY29tIiwic3ViIjoiOTk5IiwiZW1haWwiOiJhdHRhY2tlckBpZWx0cy50ZXN0IiwiZW1haWx"
                + "fdmVyaWZpZWQiOnRydWV9.";

        for (String credential : List.of(unsigned, "not-a-jwt", "a.b.c")) {
            ResponseEntity<JsonNode> response = rest.postForEntity(
                    "/api/candidates/auth/google", Map.of("credential", credential), JsonNode.class);

            assertThat(response.getStatusCode()).as("credential %s", credential)
                    .isEqualTo(HttpStatus.UNAUTHORIZED);
            assertThat(response.getBody().has("token")).isFalse();
        }
    }

    @Test
    @DisplayName("refuses a Google sign-in with no credential at all")
    void refusesAnEmptyGoogleCredential() {
        ResponseEntity<JsonNode> response = rest.postForEntity(
                "/api/candidates/auth/google", Map.of("credential", ""), JsonNode.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("says the same thing whether or not the address has an account")
    void forgottenPasswordNeverRevealsWhoHasAnAccount() {
        String registered = unique("known");
        register(registered, "Candidate", "candidate-password-1");

        // Identical status and identical body, so the endpoint cannot be used to
        // work out which addresses are on the roll. That is the usual mistake in
        // a forgotten-password flow and the reason this test exists.
        ResponseEntity<String> known = rest.postForEntity("/api/candidates/auth/forgot-password",
                Map.of("email", registered), String.class);
        ResponseEntity<String> unknown = rest.postForEntity("/api/candidates/auth/forgot-password",
                Map.of("email", unique("nobody")), String.class);

        assertThat(known.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(unknown.getStatusCode()).isEqualTo(known.getStatusCode());
        assertThat(unknown.getBody()).isEqualTo(known.getBody());
    }

    @Test
    @DisplayName("refuses a reset token it has never issued")
    void refusesAnUnknownResetToken() {
        ResponseEntity<JsonNode> response = rest.postForEntity("/api/candidates/auth/reset-password",
                Map.of("token", "not-a-token-this-server-issued", "newPassword", "brand-new-password"),
                JsonNode.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().get("error").stringValue()).isEqualTo("That reset link is no longer valid.");
    }

    @Test
    @DisplayName("refuses a reset with no token, or a password too short to be worth hashing")
    void refusesAnIncompleteReset() {
        assertThat(rest.postForEntity("/api/candidates/auth/reset-password",
                Map.of("token", "", "newPassword", "brand-new-password"), JsonNode.class)
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        assertThat(rest.postForEntity("/api/candidates/auth/reset-password",
                Map.of("token", "something", "newPassword", "short"), JsonNode.class)
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("tells the SPA that password reset is off when no mail host is configured")
    void reportsPasswordResetOffWithoutMail() {
        JsonNode providers = rest.getForEntity("/api/candidates/auth/providers", JsonNode.class).getBody();

        // This class configures no SMTP host, and that is a supported state: the
        // SPA draws no "Forgot password?" link rather than one that cannot work.
        assertThat(providers.get("passwordResetEnabled").asBoolean()).isFalse();
    }

    private UUID startAttempt(String token) {
        JsonNode created = rest.exchange("/api/attempts", HttpMethod.POST,
                new HttpEntity<>(Map.of(
                        "examId", EXAM_ID.toString(),
                        "examVersionId", VERSION_ID.toString(),
                        "sectionType", "Reading"), bearer(token)), JsonNode.class).getBody();
        return UUID.fromString(created.get("attemptId").stringValue());
    }

    @Test
    @DisplayName("re-hashes a password stored at the old cost when its owner signs in")
    void upgradesLegacyHashOnSignIn() {
        String email = unique("legacy");
        register(email, "Legacy Candidate", "candidate-password-1");

        // Put the account back the way the .NET host would have left it.
        String legacyHash = PasswordHasher.hash("candidate-password-1", 100_000);
        jdbc.update("UPDATE candidate.candidates SET password_hash = ? WHERE email = ?",
                legacyHash, email.toUpperCase(Locale.ROOT));

        assertThat(signIn(email, "candidate-password-1")).isNotBlank();

        String stored = jdbc.queryForObject(
                "SELECT password_hash FROM candidate.candidates WHERE email = ?",
                String.class, email.toUpperCase(Locale.ROOT));
        assertThat(stored).isNotEqualTo(legacyHash).startsWith("v1.600000.");

        // Upgrading is not a password change: the same password still opens the
        // account, and nothing already signed in was signed out to do it.
        assertThat(signIn(email, "candidate-password-1")).isNotBlank();
    }

    @Test
    @DisplayName("keeps the address as it was typed, and still matches it case-insensitively")
    void storesTheTypedAddressForDisplay() {
        String email = unique("Mixed.Case");
        ResponseEntity<JsonNode> registered = register(email, "Mixed Case", "candidate-password-1");

        assertThat(registered.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(registered.getBody().get("candidate").get("email").stringValue()).isEqualTo(email);

        String token = signIn(email.toUpperCase(Locale.ROOT), "candidate-password-1");
        JsonNode me = rest.exchange("/api/candidates/me", HttpMethod.GET,
                new HttpEntity<>(bearer(token)), JsonNode.class).getBody();
        assertThat(me.get("email").stringValue()).isEqualTo(email);
    }

    private ResponseEntity<JsonNode> register(String email, String displayName, String password) {
        return rest.postForEntity("/api/candidates/register",
                Map.of("email", email, "displayName", displayName, "password", password), JsonNode.class);
    }

    private String signIn(String email, String password) {
        ResponseEntity<JsonNode> response = rest.postForEntity("/api/candidates/auth/login",
                Map.of("email", email, "password", password), JsonNode.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody().get("token").stringValue();
    }

    private static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID() + "@ielts.test";
    }

    private static HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }
}
