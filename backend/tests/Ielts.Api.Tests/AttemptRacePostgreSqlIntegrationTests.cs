using System.Net;
using System.Net.Http.Json;
using System.Text.Json;
using Microsoft.Extensions.DependencyInjection;
using Xunit;

namespace Ielts.Api.Tests;

/// <summary>
/// REL-001 submit/deadline/answer race coverage and REL-004 reconnect/recovery ordering
/// against real PostgreSQL: parallel submits with one idempotency key must produce exactly
/// one immutable submission, and late mutations after submit must never be accepted.
/// </summary>
[Collection("PostgreSQL integration")]
public sealed class AttemptRacePostgreSqlIntegrationTests(PostgreSqlApiFixture fixture)
{
    [Fact]
    public async Task ParallelSubmitsWithSameKeyProduceExactlyOneSubmission()
    {
        var cancellationToken = TestContext.Current.CancellationToken;
        using var client = fixture.CreateClient();
        var attempt = await PostgreSqlApiFixture.CreateStartedAttemptAsync(client, cancellationToken);
        var questionId = GetReadingQuestionId(attempt.RootElement);
        using var saved = await client.PostAsJsonAsync(
            $"/api/attempts/{attempt.AttemptId}/answers/batch",
            new
            {
                clientInstanceId = "race-browser",
                sequence = 1,
                answerMutations = new[] { new { questionId, value = "False" } },
                reviewMutations = Array.Empty<object>()
            },
            cancellationToken);
        saved.EnsureSuccessStatusCode();

        var submits = Enumerable.Range(0, 4)
            .Select(_ => client.PostAsJsonAsync(
                $"/api/attempts/{attempt.AttemptId}/submit",
                new { idempotencyKey = "race-submit-key" },
                cancellationToken))
            .ToList();
        var responses = (await Task.WhenAll(submits)).ToList();
        var bodies = new List<string>();
        foreach (var response in responses)
        {
            using var disposed = response;
            Assert.Equal(HttpStatusCode.OK, disposed.StatusCode);
            var parsed = await disposed.Content.ReadFromJsonAsync<JsonElement>(cancellationToken);
            bodies.Add(parsed.GetProperty("outcome").GetString()!);
        }

        Assert.Equal(1, bodies.Count(outcome => outcome == "Submitted"));
        Assert.Equal(3, bodies.Count(outcome => outcome == "Duplicate"));

        await using var scope = fixture.Factory.Services.CreateAsyncScope();
        var db = scope.ServiceProvider.GetRequiredService<Ielts.Attempt.Infrastructure.AttemptDbContext>();
        var stored = await db.Attempts.FindAsync([attempt.AttemptId], cancellationToken);
        Assert.NotNull(stored);
        Assert.Equal("Submitted", stored!.Status.ToString());
        Assert.Single(db.OutboxMessages.Where(message => message.AggregateId == attempt.AttemptId).ToList());
    }

    [Fact]
    public async Task ParallelMutationsWithSameSequenceYieldOneAcceptedAndDuplicates()
    {
        var cancellationToken = TestContext.Current.CancellationToken;
        using var client = fixture.CreateClient();
        var attempt = await PostgreSqlApiFixture.CreateStartedAttemptAsync(client, cancellationToken);
        var questionId = GetReadingQuestionId(attempt.RootElement);
        var payload = new
        {
            clientInstanceId = "race-mutation-browser",
            sequence = 7,
            answerMutations = new[] { new { questionId, value = "Not Given" } },
            reviewMutations = Array.Empty<object>()
        };

        var requests = Enumerable.Range(0, 4)
            .Select(_ => client.PostAsJsonAsync($"/api/attempts/{attempt.AttemptId}/answers/batch", payload, cancellationToken))
            .ToList();
        var responses = (await Task.WhenAll(requests)).ToList();
        var outcomes = new List<string>();
        foreach (var response in responses)
        {
            using var disposed = response;
            Assert.Equal(HttpStatusCode.OK, disposed.StatusCode);
            var parsed = await disposed.Content.ReadFromJsonAsync<JsonElement>(cancellationToken);
            outcomes.Add(parsed.GetProperty("outcome").GetString()!);
        }

        Assert.Equal(1, outcomes.Count(outcome => outcome == "Accepted"));
        Assert.Equal(3, outcomes.Count(outcome => outcome == "Duplicate"));

        using var resumed = await client.GetAsync($"/api/attempts/{attempt.AttemptId}", cancellationToken);
        var resumedBody = await resumed.Content.ReadFromJsonAsync<JsonElement>(cancellationToken);
        Assert.Equal("Not Given", resumedBody.GetProperty("answers").GetProperty(questionId.ToString()).GetString());
        Assert.Equal(7, resumedBody.GetProperty("lastAcceptedSequence").GetInt64());
    }

    [Fact]
    public async Task LateMutationAfterSubmitIsRejectedAndDoesNotChangeSubmission()
    {
        var cancellationToken = TestContext.Current.CancellationToken;
        using var client = fixture.CreateClient();
        var attempt = await PostgreSqlApiFixture.CreateStartedAttemptAsync(client, cancellationToken);
        var questionId = GetReadingQuestionId(attempt.RootElement);
        using var submitted = await client.PostAsJsonAsync(
            $"/api/attempts/{attempt.AttemptId}/submit",
            new { idempotencyKey = "late-submit-key" },
            cancellationToken);
        submitted.EnsureSuccessStatusCode();

        using var late = await client.PostAsJsonAsync(
            $"/api/attempts/{attempt.AttemptId}/answers/batch",
            new
            {
                clientInstanceId = "reconnect-browser",
                sequence = 9,
                answerMutations = new[] { new { questionId, value = "False" } },
                reviewMutations = Array.Empty<object>()
            },
            cancellationToken);
        Assert.Equal(HttpStatusCode.Conflict, late.StatusCode);

        using var resumed = await client.GetAsync($"/api/attempts/{attempt.AttemptId}", cancellationToken);
        var resumedBody = await resumed.Content.ReadFromJsonAsync<JsonElement>(cancellationToken);
        Assert.Equal("Submitted", resumedBody.GetProperty("status").GetString());
        Assert.False(resumedBody.GetProperty("answers").TryGetProperty(questionId.ToString(), out _));
    }

    private static Guid GetReadingQuestionId(JsonElement attempt)
    {
        var sections = attempt.GetProperty("snapshot").GetProperty("sections");
        var reading = sections.EnumerateArray().Single(section => section.GetProperty("type").GetString() == "Reading");
        return reading.GetProperty("parts")[0].GetProperty("questionGroups")[0].GetProperty("questions")[0].GetProperty("id").GetGuid();
    }
}
