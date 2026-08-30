package com.ielts.api.admin;

import static org.assertj.core.api.Assertions.assertThat;

import tools.jackson.databind.JsonNode;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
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

/**
 * Ports the .NET host's admin integration tests. Each one pins a rule that a
 * console user can otherwise talk themselves past: a revoked token must stop
 * working at once, and the platform must never be left without an administrator.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@Testcontainers
@TestPropertySource(properties = {
        "ielts.admin.jwt.secret-key=integration-test-admin-jwt-secret-key-32ch",
        "ielts.admin.seed.email=admin@ielts.test",
        "ielts.admin.seed.password=seed-admin-password",
        // Raised out of the way, as the .NET test host does: these tests log in
        // many times and are not the place the limiter is exercised.
        "ielts.rate-limiting.admin-login-permit-limit=1000",
        "ielts.rate-limiting.public-api-permit-limit=1000"
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class AdminPostgreSqlIntegrationTests {

    private static final String SEED_EMAIL = "admin@ielts.test";
    private static final String SEED_PASSWORD = "seed-admin-password";

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired
    private TestRestTemplate rest;

    @Test
    @DisplayName("a deactivated user's tokens stop working immediately")
    void deactivatedUserTokensAreRevokedImmediately() {
        String adminToken = login(SEED_EMAIL, SEED_PASSWORD);
        String email = uniqueEmail("deactivate");
        String userId = createUser(adminToken, email, "editor-password-1", "Editor");

        String editorToken = login(email, "editor-password-1");
        // The editor's own endpoint works while the account is active.
        assertThat(changeOwnPassword(editorToken, "editor-password-1", "editor-password-2").getStatusCode())
                .isEqualTo(HttpStatus.OK);

        String reissuedEditorToken = login(email, "editor-password-2");
        assertThat(setStatus(adminToken, userId, false).getStatusCode()).isEqualTo(HttpStatus.OK);

        // Same token, one deactivation later: no longer authenticated.
        assertThat(changeOwnPassword(reissuedEditorToken, "editor-password-2", "editor-password-3").getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        // And the account can no longer log in at all.
        assertThat(loginResponse(email, "editor-password-2").getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("resetting a password revokes tokens already issued")
    void passwordResetRevokesExistingTokens() {
        String adminToken = login(SEED_EMAIL, SEED_PASSWORD);
        String email = uniqueEmail("reset");
        String userId = createUser(adminToken, email, "editor-password-1", "Editor");

        String editorToken = login(email, "editor-password-1");
        assertThat(changeOwnPassword(editorToken, "editor-password-1", "editor-password-2").getStatusCode())
                .isEqualTo(HttpStatus.OK);

        String reissuedEditorToken = login(email, "editor-password-2");
        ResponseEntity<JsonNode> reset = rest.exchange(
                "/api/admin/users/" + userId + "/password",
                HttpMethod.PUT,
                new HttpEntity<>(Map.of("newPassword", "reset-by-admin-1"), bearer(adminToken)),
                JsonNode.class);
        assertThat(reset.getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(changeOwnPassword(reissuedEditorToken, "editor-password-2", "editor-password-3").getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(loginResponse(email, "reset-by-admin-1").getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("an admin cannot deactivate their own account")
    void adminCannotDeactivateOwnAccount() {
        String adminToken = login(SEED_EMAIL, SEED_PASSWORD);
        String ownId = findUserId(adminToken, SEED_EMAIL.toUpperCase());

        ResponseEntity<JsonNode> response = setStatus(adminToken, ownId, false);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().get("error").asText()).isEqualTo("You cannot deactivate your own account.");
    }

    @Test
    @DisplayName("the last active administrator cannot be deactivated")
    void lastActiveAdministratorCannotBeDeactivated() {
        String adminToken = login(SEED_EMAIL, SEED_PASSWORD);
        String secondAdminEmail = uniqueEmail("second-admin");
        String secondAdminId = createUser(adminToken, secondAdminEmail, "second-admin-pw-1", "Admin");

        // Two active admins, so switching one off is allowed.
        assertThat(setStatus(adminToken, secondAdminId, false).getStatusCode()).isEqualTo(HttpStatus.OK);

        // The seed admin is now the only active one. The guard fires before the
        // "already inactive" check, so even a repeat of the same call is refused
        // with the administrator rule rather than a duplicate-state message.
        ResponseEntity<JsonNode> response = setStatus(adminToken, secondAdminId, false);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().get("error").asText())
                .isEqualTo("At least one active administrator is required.");
    }

    @Test
    @DisplayName("a staff address is listed as it was typed, and still matches case-insensitively")
    void staffAddressIsListedAsTyped() {
        String adminToken = login(SEED_EMAIL, SEED_PASSWORD);
        String typed = "Mixed.Case-" + java.util.UUID.randomUUID() + "@School.Edu";
        createUser(adminToken, typed, "mixed-case-pw-1", "Editor");

        ResponseEntity<JsonNode> listing = rest.exchange("/api/admin/users", HttpMethod.GET,
                new HttpEntity<>(bearer(adminToken)), JsonNode.class);
        boolean listedAsTyped = false;
        for (JsonNode user : listing.getBody().get("users")) {
            if (typed.equals(user.get("email").asText())) {
                listedAsTyped = true;
            }
        }
        // The upper-cased form is the matching key and stays behind the
        // repository. Showing it was how every address in the console, and every
        // marker-of-record stamped on an essay, ended up in capitals.
        assertThat(listedAsTyped).as("the console lists the address as typed").isTrue();

        // Matching is unchanged: the same account signs in with it in capitals.
        assertThat(loginResponse(typed.toUpperCase(java.util.Locale.ROOT), "mixed-case-pw-1").getStatusCode())
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("the user listing never exposes password hashes")
    void userListingNeverExposesPasswordHashes() {
        String adminToken = login(SEED_EMAIL, SEED_PASSWORD);
        createUser(adminToken, uniqueEmail("listing"), "listing-password-1", "Editor");

        ResponseEntity<String> response = rest.exchange(
                "/api/admin/users", HttpMethod.GET, new HttpEntity<>(bearer(adminToken)), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).doesNotContain("passwordHash", "PasswordHash", "v1.100000.");
    }

    @Test
    @DisplayName("an editor cannot manage users")
    void editorCannotManageUsers() {
        String adminToken = login(SEED_EMAIL, SEED_PASSWORD);
        String email = uniqueEmail("editor-guard");
        createUser(adminToken, email, "editor-password-1", "Editor");
        String editorToken = login(email, "editor-password-1");

        assertThat(rest.exchange("/api/admin/users", HttpMethod.GET,
                new HttpEntity<>(bearer(editorToken)), JsonNode.class).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);

        assertThat(rest.exchange("/api/admin/users", HttpMethod.POST,
                new HttpEntity<>(Map.of("email", uniqueEmail("nope"), "password", "another-password-1",
                        "role", "Admin"), bearer(editorToken)), JsonNode.class).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("a token signed with another key is not accepted")
    void tokenSignedWithAnotherKeyIsRejected() {
        String forged = io.jsonwebtoken.Jwts.builder()
                .issuer("ielts-api")
                .audience().add("ielts-admin").and()
                .subject("00000000-0000-0000-0000-000000000001")
                .claim("role", "Admin")
                .claim("tokenVersion", 0)
                .expiration(new java.util.Date(System.currentTimeMillis() + 60_000))
                .signWith(new javax.crypto.spec.SecretKeySpec(
                        "a-completely-different-signing-key-32ch".getBytes(java.nio.charset.StandardCharsets.UTF_8),
                        "HmacSHA256"))
                .compact();

        assertThat(rest.exchange("/api/admin/users", HttpMethod.GET,
                new HttpEntity<>(bearer(forged)), JsonNode.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private static String uniqueEmail(String prefix) {
        return prefix + "-" + java.util.UUID.randomUUID() + "@ielts.test";
    }

    private static HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }

    private ResponseEntity<JsonNode> loginResponse(String email, String password) {
        return rest.postForEntity("/api/admin/auth/login",
                Map.of("email", email, "password", password), JsonNode.class);
    }

    private String login(String email, String password) {
        ResponseEntity<JsonNode> response = loginResponse(email, password);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return response.getBody().get("token").asText();
    }

    private ResponseEntity<JsonNode> changeOwnPassword(String token, String currentPassword, String newPassword) {
        return rest.exchange("/api/admin/auth/password", HttpMethod.PUT,
                new HttpEntity<>(Map.of("currentPassword", currentPassword, "newPassword", newPassword), bearer(token)),
                JsonNode.class);
    }

    private ResponseEntity<JsonNode> setStatus(String token, String userId, boolean isActive) {
        return rest.exchange("/api/admin/users/" + userId + "/status", HttpMethod.PUT,
                new HttpEntity<>(Map.of("isActive", isActive), bearer(token)), JsonNode.class);
    }

    private String createUser(String token, String email, String password, String role) {
        ResponseEntity<JsonNode> response = rest.exchange("/api/admin/users", HttpMethod.POST,
                new HttpEntity<>(Map.of("email", email, "password", password, "role", role), bearer(token)),
                JsonNode.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return response.getBody().get("user").get("id").asText();
    }

    private String findUserId(String token, String email) {
        ResponseEntity<JsonNode> response = rest.exchange("/api/admin/users", HttpMethod.GET,
                new HttpEntity<>(bearer(token)), JsonNode.class);
        for (JsonNode user : response.getBody().get("users")) {
            if (user.get("email").asText().equalsIgnoreCase(email)) {
                return user.get("id").asText();
            }
        }
        throw new AssertionError("No admin user with email " + email);
    }
}
