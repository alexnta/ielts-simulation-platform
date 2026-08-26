using System.Net;
using System.Net.Http.Headers;
using System.Net.Http.Json;
using System.Text.Json;
using Ielts.Admin.Domain;
using Ielts.Admin.Infrastructure;
using Xunit;

namespace Ielts.Api.Tests;

[Collection("PostgreSQL integration")]
public sealed class AdminCatalogPostgreSqlIntegrationTests(PostgreSqlApiFixture fixture)
{
    [Fact]
    public async Task AdminCatalogWorkflowIsAuthenticatedAndPublishedVersionsAreImmutable()
    {
        var cancellationToken = TestContext.Current.CancellationToken;
        using var anonymousClient = fixture.CreateClient();

        using var unauthorized = await anonymousClient.GetAsync("/api/admin/catalog/exams", cancellationToken);
        Assert.Equal(HttpStatusCode.Unauthorized, unauthorized.StatusCode);

        using var client = fixture.CreateClient();
        await AuthenticateAsync(client, cancellationToken);
        var sourceId = Guid.NewGuid().ToString();
        var code = $"ADMIN-IMPORT-{Guid.NewGuid():N}";
        var sourceJson = CreateSourceJson(sourceId);

        using var imported = await client.PostAsJsonAsync(
            "/api/admin/catalog/imports",
            new { examCode = code, examName = "Admin import test", sourceJson },
            cancellationToken);
        Assert.Equal(HttpStatusCode.Created, imported.StatusCode);
        var importedBody = await imported.Content.ReadFromJsonAsync<JsonElement>(cancellationToken);
        var examId = importedBody.GetProperty("examId").GetGuid();
        var versionId = importedBody.GetProperty("examVersionId").GetGuid();
        Assert.Equal("Imported", importedBody.GetProperty("outcome").GetString());

        using var duplicate = await client.PostAsJsonAsync(
            "/api/admin/catalog/imports",
            new { examCode = code, sourceJson },
            cancellationToken);
        Assert.Equal(HttpStatusCode.OK, duplicate.StatusCode);
        Assert.Equal("Duplicate", (await duplicate.Content.ReadFromJsonAsync<JsonElement>(cancellationToken)).GetProperty("outcome").GetString());

        using var detailsResponse = await client.GetAsync($"/api/admin/catalog/exams/{examId}/versions/{versionId}", cancellationToken);
        detailsResponse.EnsureSuccessStatusCode();
        var details = await detailsResponse.Content.ReadFromJsonAsync<JsonElement>(cancellationToken);
        var questionId = details.GetProperty("sections")[0].GetProperty("parts")[0]
            .GetProperty("questionGroups")[0].GetProperty("questions")[0].GetProperty("id").GetGuid();

        using var update = await client.PutAsJsonAsync(
            $"/api/admin/catalog/exams/{examId}/versions/{versionId}/answer-keys",
            AnswerKeyPayload(questionId, ["True", "TRUE"]),
            cancellationToken);
        update.EnsureSuccessStatusCode();

        using var publish = await client.PostAsync($"/api/admin/catalog/exams/{examId}/versions/{versionId}/publish", null, cancellationToken);
        publish.EnsureSuccessStatusCode();
        Assert.Equal("Published", (await publish.Content.ReadFromJsonAsync<JsonElement>(cancellationToken)).GetProperty("outcome").GetString());

        using var publishDuplicate = await client.PostAsync($"/api/admin/catalog/exams/{examId}/versions/{versionId}/publish", null, cancellationToken);
        publishDuplicate.EnsureSuccessStatusCode();
        Assert.Equal("Duplicate", (await publishDuplicate.Content.ReadFromJsonAsync<JsonElement>(cancellationToken)).GetProperty("outcome").GetString());

        using var immutable = await client.PutAsJsonAsync(
            $"/api/admin/catalog/exams/{examId}/versions/{versionId}/answer-keys",
            AnswerKeyPayload(questionId, ["False"]),
            cancellationToken);
        Assert.Equal(HttpStatusCode.Forbidden, immutable.StatusCode);

        using var candidate = await anonymousClient.GetAsync($"/api/catalog/exams/{examId}/versions/{versionId}", cancellationToken);
        candidate.EnsureSuccessStatusCode();
        var candidateJson = await candidate.Content.ReadAsStringAsync(cancellationToken);
        Assert.DoesNotContain("acceptedAnswers", candidateJson, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain("answerKey", candidateJson, StringComparison.OrdinalIgnoreCase);
    }

    private static async Task AuthenticateAsync(HttpClient client, CancellationToken cancellationToken)
    {
        using var response = await client.PostAsJsonAsync(
            "/api/admin/auth/login",
            new { email = "admin@test.local", password = "integration-admin-password" },
            cancellationToken);
        response.EnsureSuccessStatusCode();
        var body = await response.Content.ReadFromJsonAsync<JsonElement>(cancellationToken);
        client.DefaultRequestHeaders.Authorization = new AuthenticationHeaderValue("Bearer", body.GetProperty("token").GetString());
    }

    private static object AnswerKeyPayload(Guid questionId, IReadOnlyList<string> acceptedAnswers) =>
        new { answers = new[] { new { questionId, acceptedAnswers } } };

    private static string CreateSourceJson(string sourceId) => $$"""
        {
          "id": "{{sourceId}}",
          "title": "Imported source",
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

public sealed class AdminDomainTests
{
    [Fact]
    public void AdminPasswordHasherRoundTripsAndRejectsWrongPassword()
    {
        var hash = AdminPasswordHasher.Hash("correct-password");

        Assert.True(AdminPasswordHasher.Verify(hash, "correct-password"));
        Assert.False(AdminPasswordHasher.Verify(hash, "wrong-password"));
    }
}
