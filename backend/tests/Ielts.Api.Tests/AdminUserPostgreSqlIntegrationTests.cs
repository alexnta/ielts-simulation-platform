using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Text.Json;
using Xunit;

namespace Ielts.Api.Tests;

[Collection("PostgreSQL integration")]
public sealed class AdminUserPostgreSqlIntegrationTests(PostgreSqlApiFixture fixture)
{
    private static int editorCounter;

    [Fact]
    public async Task EditorCanImportAndEditAnswersButCannotPublishOrManageUsers()
    {
        var cancellationToken = TestContext.Current.CancellationToken;
        using var adminClient = await CreateAdminClientAsync(cancellationToken);
        var editor = await CreateEditorAsync(adminClient, cancellationToken);

        using var editorClient = fixture.CreateClient();
        await AuthenticateAsync(editorClient, editor.Email, editor.Password, cancellationToken);

        using var import = await editorClient.PostAsJsonAsync(
            "/api/admin/catalog/imports",
            new { examCode = editor.Code, sourceJson = CreateSourceJson($"source-{Guid.NewGuid():N}") },
            cancellationToken);
        Assert.Equal(HttpStatusCode.Created, import.StatusCode);
        var importedBody = await import.Content.ReadFromJsonAsync<JsonElement>(cancellationToken);
        var examId = importedBody.GetProperty("examId").GetGuid();
        var versionId = importedBody.GetProperty("examVersionId").GetGuid();

        using var details = await editorClient.GetAsync($"/api/admin/catalog/exams/{examId}/versions/{versionId}", cancellationToken);
        details.EnsureSuccessStatusCode();
        var questionId = (await details.Content.ReadFromJsonAsync<JsonElement>(cancellationToken))
            .GetProperty("sections")[0].GetProperty("parts")[0]
            .GetProperty("questionGroups")[0].GetProperty("questions")[0].GetProperty("id").GetGuid();

        using var answerKeys = await editorClient.PutAsJsonAsync(
            $"/api/admin/catalog/exams/{examId}/versions/{versionId}/answer-keys",
            AnswerKeyPayload(questionId, ["True"]),
            cancellationToken);
        Assert.Equal(HttpStatusCode.OK, answerKeys.StatusCode);

        using var publish = await editorClient.PostAsync($"/api/admin/catalog/exams/{examId}/versions/{versionId}/publish", null, cancellationToken);
        Assert.Equal(HttpStatusCode.Forbidden, publish.StatusCode);

        using var listUsers = await editorClient.GetAsync("/api/admin/users", cancellationToken);
        Assert.Equal(HttpStatusCode.Forbidden, listUsers.StatusCode);
    }

    [Fact]
    public async Task DeactivatedUserTokensAreRevokedImmediately()
    {
        var cancellationToken = TestContext.Current.CancellationToken;
        using var adminClient = await CreateAdminClientAsync(cancellationToken);
        var editor = await CreateEditorAsync(adminClient, cancellationToken);

        using var editorClient = fixture.CreateClient();
        await AuthenticateAsync(editorClient, editor.Email, editor.Password, cancellationToken);
        using var before = await editorClient.GetAsync("/api/admin/catalog/exams", cancellationToken);
        Assert.Equal(HttpStatusCode.OK, before.StatusCode);

        using var deactivate = await adminClient.PutAsJsonAsync(
            $"/api/admin/users/{editor.Id}/status",
            new { isActive = false },
            cancellationToken);
        Assert.Equal(HttpStatusCode.OK, deactivate.StatusCode);

        using var after = await editorClient.GetAsync("/api/admin/catalog/exams", cancellationToken);
        Assert.Equal(HttpStatusCode.Unauthorized, after.StatusCode);

        using var relogin = await fixture.CreateClient().PostAsJsonAsync(
            "/api/admin/auth/login",
            new { email = editor.Email, password = editor.Password },
            cancellationToken);
        Assert.Equal(HttpStatusCode.Unauthorized, relogin.StatusCode);
    }

    [Fact]
    public async Task PasswordResetRevokesExistingTokens()
    {
        var cancellationToken = TestContext.Current.CancellationToken;
        using var adminClient = await CreateAdminClientAsync(cancellationToken);
        var editor = await CreateEditorAsync(adminClient, cancellationToken);

        using var editorClient = fixture.CreateClient();
        await AuthenticateAsync(editorClient, editor.Email, editor.Password, cancellationToken);
        using var before = await editorClient.GetAsync("/api/admin/catalog/exams", cancellationToken);
        Assert.Equal(HttpStatusCode.OK, before.StatusCode);

        var newPassword = "editor-new-password-123";
        using var reset = await adminClient.PutAsJsonAsync(
            $"/api/admin/users/{editor.Id}/password",
            new { newPassword },
            cancellationToken);
        Assert.Equal(HttpStatusCode.OK, reset.StatusCode);

        using var after = await editorClient.GetAsync("/api/admin/catalog/exams", cancellationToken);
        Assert.Equal(HttpStatusCode.Unauthorized, after.StatusCode);

        using var oldLogin = await fixture.CreateClient().PostAsJsonAsync(
            "/api/admin/auth/login",
            new { email = editor.Email, password = editor.Password },
            cancellationToken);
        Assert.Equal(HttpStatusCode.Unauthorized, oldLogin.StatusCode);

        using var newLogin = await fixture.CreateClient().PostAsJsonAsync(
            "/api/admin/auth/login",
            new { email = editor.Email, password = newPassword },
            cancellationToken);
        Assert.Equal(HttpStatusCode.OK, newLogin.StatusCode);
    }

    [Fact]
    public async Task AdminCannotDeactivateOwnAccount()
    {
        var cancellationToken = TestContext.Current.CancellationToken;
        var (adminClient, token) = await CreateAdminClientWithTokenAsync(cancellationToken);
        using (adminClient)
        {
            var adminId = ParseSubjectFromToken(token);

            using var response = await adminClient.PutAsJsonAsync(
                $"/api/admin/users/{adminId}/status",
                new { isActive = false },
                cancellationToken);
            Assert.Equal(HttpStatusCode.BadRequest, response.StatusCode);
        }
    }

    [Fact]
    public async Task UserListingNeverExposesPasswordHashes()
    {
        var cancellationToken = TestContext.Current.CancellationToken;
        using var adminClient = await CreateAdminClientAsync(cancellationToken);
        await CreateEditorAsync(adminClient, cancellationToken);

        using var response = await adminClient.GetAsync("/api/admin/users", cancellationToken);
        response.EnsureSuccessStatusCode();
        var body = await response.Content.ReadAsStringAsync(cancellationToken);
        Assert.DoesNotContain("passwordHash", body, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain("password", body, StringComparison.OrdinalIgnoreCase);
    }

    private async Task<HttpClient> CreateAdminClientAsync(CancellationToken cancellationToken)
    {
        var (client, _) = await CreateAdminClientWithTokenAsync(cancellationToken);
        return client;
    }

    private async Task<(HttpClient Client, string Token)> CreateAdminClientWithTokenAsync(CancellationToken cancellationToken)
    {
        var client = fixture.CreateClient();
        var token = await AuthenticateAsync(client, "admin@test.local", "integration-admin-password", cancellationToken);
        return (client, token);
    }

    private static async Task<string> AuthenticateAsync(HttpClient client, string email, string password, CancellationToken cancellationToken)
    {
        using var response = await client.PostAsJsonAsync(
            "/api/admin/auth/login",
            new { email, password },
            cancellationToken);
        response.EnsureSuccessStatusCode();
        var body = await response.Content.ReadFromJsonAsync<JsonElement>(cancellationToken);
        var token = body.GetProperty("token").GetString() ?? throw new InvalidOperationException("Login response has no token.");
        client.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", token);
        return token;
    }

    private static async Task<(Guid Id, string Email, string Password, string Code)> CreateEditorAsync(HttpClient adminClient, CancellationToken cancellationToken)
    {
        var email = $"editor-{Interlocked.Increment(ref editorCounter)}-{Guid.NewGuid():N}@test.local";
        const string password = "editor-initial-password";
        using var response = await adminClient.PostAsJsonAsync(
            "/api/admin/users",
            new { email, password, role = "Editor" },
            cancellationToken);
        response.EnsureSuccessStatusCode();
        var body = await response.Content.ReadFromJsonAsync<JsonElement>(cancellationToken);
        return (
            body.GetProperty("user").GetProperty("id").GetGuid(),
            email,
            password,
            $"EDITOR-IMPORT-{Guid.NewGuid():N}");
    }

    private static Guid ParseSubjectFromToken(string token)
    {
        var payload = token.Split('.')[1].Replace('-', '+').Replace('_', '/');
        while (payload.Length % 4 != 0)
        {
            payload += '=';
        }

        using var document = JsonDocument.Parse(Convert.FromBase64String(payload));
        return Guid.Parse(document.RootElement.GetProperty("sub").GetString()!);
    }

    private static object AnswerKeyPayload(Guid questionId, IReadOnlyList<string> acceptedAnswers) =>
        new { answers = new[] { new { questionId, acceptedAnswers } } };

    private static string CreateSourceJson(string sourceId) => $$"""
        {
          "id": "{{sourceId}}",
          "title": "Role boundary source",
          "passages": [{
            "id": "{{Guid.NewGuid()}}",
            "passage_number": 1,
            "title": "A passage",
            "content": "A source passage.",
            "question_groups": [{
              "id": "{{Guid.NewGuid()}}",
              "group_order": 1,
              "question_type": "true-false-not-given",
              "instructions": "Choose True, False or Not Given.",
              "questions": [{
                "id": "{{Guid.NewGuid()}}",
                "question_order": 1,
                "text": "This is a source statement.",
                "answer": "True"
              }]
            }]
          }]
        }
        """;
}
