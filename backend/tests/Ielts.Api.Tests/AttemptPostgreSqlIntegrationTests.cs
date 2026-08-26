using System.Net;
using System.Net.Http.Json;
using System.Text.Json;
using Ielts.Attempt.Infrastructure;
using Microsoft.AspNetCore.Hosting;
using Microsoft.AspNetCore.Mvc.Testing;
using Microsoft.Extensions.DependencyInjection;
using Testcontainers.PostgreSql;
using Xunit;

namespace Ielts.Api.Tests;

[Collection("PostgreSQL integration")]
public sealed class AttemptPostgreSqlIntegrationTests(PostgreSqlApiFixture fixture)
{
    [Fact]
    public async Task AnswerBatchIsIdempotentAndPersistsAcrossRequests()
    {
        var cancellationToken = TestContext.Current.CancellationToken;
        using var client = fixture.CreateClient();
        var attempt = await PostgreSqlApiFixture.CreateStartedAttemptAsync(client, cancellationToken);
        var questionId = GetReadingQuestionId(attempt.RootElement);
        var payload = new
        {
            clientInstanceId = "integration-browser",
            sequence = 1,
            answerMutations = new[] { new { questionId, value = "False" } },
            reviewMutations = new[] { new { questionId, isFlagged = true } }
        };

        using var accepted = await client.PostAsJsonAsync($"/api/attempts/{attempt.AttemptId}/answers/batch", payload, cancellationToken);
        using var duplicate = await client.PostAsJsonAsync($"/api/attempts/{attempt.AttemptId}/answers/batch", payload, cancellationToken);
        Assert.Equal(HttpStatusCode.OK, accepted.StatusCode);
        Assert.Equal(HttpStatusCode.OK, duplicate.StatusCode);
        Assert.Equal("Accepted", (await accepted.Content.ReadFromJsonAsync<JsonElement>(cancellationToken)).GetProperty("outcome").GetString());
        Assert.Equal("Duplicate", (await duplicate.Content.ReadFromJsonAsync<JsonElement>(cancellationToken)).GetProperty("outcome").GetString());

        using var resumed = await client.GetAsync($"/api/attempts/{attempt.AttemptId}", cancellationToken);
        var resumedBody = await resumed.Content.ReadFromJsonAsync<JsonElement>(cancellationToken);
        Assert.Equal("False", resumedBody.GetProperty("answers").GetProperty(questionId.ToString()).GetString());
        Assert.True(resumedBody.GetProperty("reviewFlags").GetProperty(questionId.ToString()).GetBoolean());

        await using var scope = fixture.Factory.Services.CreateAsyncScope();
        var db = scope.ServiceProvider.GetRequiredService<AttemptDbContext>();
        var stored = await db.Attempts.FindAsync([attempt.AttemptId], cancellationToken);
        Assert.NotNull(stored);
        Assert.Equal(1, stored.LastAcceptedSequence);
    }

    [Fact]
    public async Task SubmitIsIdempotentAndWritesOneOutboxMessage()
    {
        var cancellationToken = TestContext.Current.CancellationToken;
        using var client = fixture.CreateClient();
        var attempt = await PostgreSqlApiFixture.CreateStartedAttemptAsync(client, cancellationToken);

        using var first = await client.PostAsJsonAsync(
            $"/api/attempts/{attempt.AttemptId}/submit",
            new { idempotencyKey = "integration-submit-1" },
            cancellationToken);
        using var duplicate = await client.PostAsJsonAsync(
            $"/api/attempts/{attempt.AttemptId}/submit",
            new { idempotencyKey = "integration-submit-1" },
            cancellationToken);
        using var conflict = await client.PostAsJsonAsync(
            $"/api/attempts/{attempt.AttemptId}/submit",
            new { idempotencyKey = "integration-submit-2" },
            cancellationToken);

        Assert.Equal(HttpStatusCode.OK, first.StatusCode);
        Assert.Equal(HttpStatusCode.OK, duplicate.StatusCode);
        Assert.Equal(HttpStatusCode.Conflict, conflict.StatusCode);
        Assert.Equal("Submitted", (await first.Content.ReadFromJsonAsync<JsonElement>(cancellationToken)).GetProperty("outcome").GetString());
        Assert.Equal("Duplicate", (await duplicate.Content.ReadFromJsonAsync<JsonElement>(cancellationToken)).GetProperty("outcome").GetString());

        await using var scope = fixture.Factory.Services.CreateAsyncScope();
        var db = scope.ServiceProvider.GetRequiredService<AttemptDbContext>();
        var messages = db.OutboxMessages.Where(message => message.AggregateId == attempt.AttemptId).ToList();
        Assert.Single(messages);
        Assert.Equal("AttemptSubmitted", messages[0].EventType);
    }

    private static Guid GetReadingQuestionId(JsonElement attempt)
    {
        var sections = attempt.GetProperty("snapshot").GetProperty("sections");
        var reading = sections.EnumerateArray().Single(section => section.GetProperty("type").GetString() == "Reading");
        return reading.GetProperty("parts")[0].GetProperty("questionGroups")[0].GetProperty("questions")[0].GetProperty("id").GetGuid();
    }
}

[CollectionDefinition("PostgreSQL integration", DisableParallelization = true)]
public sealed class PostgreSqlIntegrationGroup : ICollectionFixture<PostgreSqlApiFixture>;

public sealed class PostgreSqlApiFixture : IAsyncLifetime
{
    private readonly PostgreSqlContainer container = new PostgreSqlBuilder("postgres:17-alpine")
        .WithDatabase("ielts_test")
        .WithUsername("ielts")
        .WithPassword("test-password")
        .Build();

    public WebApplicationFactory<Program> Factory { get; private set; } = null!;

    public HttpClient CreateClient() => Factory.CreateClient();

    public async ValueTask InitializeAsync()
    {
        await container.StartAsync();
        Factory = new WebApplicationFactory<Program>().WithWebHostBuilder(builder =>
        {
            builder.UseEnvironment("Development");
            builder.UseSetting("ConnectionStrings:Ielts", container.GetConnectionString());
            builder.UseSetting("Admin:Jwt:SecretKey", "integration-test-admin-secret-key-123456");
            builder.UseSetting("Admin:Seed:Email", "admin@test.local");
            builder.UseSetting("Admin:Seed:Password", "integration-admin-password");
            builder.UseSetting("RateLimiting:AdminLoginPermitLimit", "1000");
            builder.UseSetting("RateLimiting:PublicApiPermitLimit", "1000");
        });
    }

    public async ValueTask DisposeAsync()
    {
        await Factory.DisposeAsync();
        await container.DisposeAsync();
    }

    public static async Task<(Guid AttemptId, JsonElement RootElement)> CreateStartedAttemptAsync(HttpClient client, CancellationToken cancellationToken)
    {
        using var created = await client.PostAsJsonAsync(
            "/api/attempts",
            new
            {
                examId = Guid.Parse("10000000-0000-0000-0000-000000000001"),
                examVersionId = Guid.Parse("20000000-0000-0000-0000-000000000003"),
                candidateName = "Integration Candidate",
                sectionType = "Reading"
            },
            cancellationToken);
        created.EnsureSuccessStatusCode();
        var createdBody = await created.Content.ReadFromJsonAsync<JsonElement>(cancellationToken);
        var attemptId = createdBody.GetProperty("attemptId").GetGuid();

        using var started = await client.PostAsync($"/api/attempts/{attemptId}/start", null, cancellationToken);
        started.EnsureSuccessStatusCode();
        return (attemptId, await started.Content.ReadFromJsonAsync<JsonElement>(cancellationToken));
    }
}
