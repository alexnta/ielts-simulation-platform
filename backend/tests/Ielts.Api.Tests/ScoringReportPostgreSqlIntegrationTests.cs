using System.Net;
using System.Net.Http.Json;
using System.Text.Json;
using Ielts.Attempt.Infrastructure;
using Ielts.Report.Infrastructure;
using Ielts.Scoring.Infrastructure;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.DependencyInjection;
using Xunit;

namespace Ielts.Api.Tests;

[Collection("PostgreSQL integration")]
public sealed class ScoringReportPostgreSqlIntegrationTests(PostgreSqlApiFixture fixture)
{
    [Fact]
    public async Task SubmittedReadingAttemptIsGradedAndExposedThroughReport()
    {
        var cancellationToken = TestContext.Current.CancellationToken;
        using var client = fixture.CreateClient();
        var attempt = await PostgreSqlApiFixture.CreateStartedAttemptAsync(client, cancellationToken);
        var questions = GetReadingQuestions(attempt.RootElement);
        Assert.True(questions.Count >= 4, "Seed Reading section must contain at least four questions.");
        var answers = new Dictionary<Guid, object>
        {
            [questions[0]] = "False",
            [questions[1]] = "resources",
            [questions[2]] = "food",
            [questions[3]] = "not-a-heading"
        };
        using var saved = await client.PostAsJsonAsync(
            $"/api/attempts/{attempt.AttemptId}/answers/batch",
            new
            {
                clientInstanceId = "scoring-browser",
                sequence = 1,
                answerMutations = answers.Select(item => new { questionId = item.Key, value = item.Value }).ToList(),
                reviewMutations = Array.Empty<object>()
            },
            cancellationToken);
        saved.EnsureSuccessStatusCode();
        using var submitted = await client.PostAsJsonAsync(
            $"/api/attempts/{attempt.AttemptId}/submit",
            new { idempotencyKey = "scoring-submit-1" },
            cancellationToken);
        submitted.EnsureSuccessStatusCode();

        var report = await PollReportAsync(client, attempt.AttemptId, cancellationToken);
        Assert.NotNull(report);
        Assert.Equal(3, report.Value.GetProperty("correctCount").GetInt32());
        Assert.Equal(4, report.Value.GetProperty("objectiveQuestionCount").GetInt32());
        Assert.Equal(4, report.Value.GetProperty("answeredCount").GetInt32());
        Assert.Equal(7.0m, report.Value.GetProperty("band").GetDecimal());
        Assert.True(report.Value.GetProperty("isBandProvisional").GetBoolean());
        Assert.Equal(4, report.Value.GetProperty("questions").GetArrayLength());
        var outcomes = report.Value.GetProperty("questions").EnumerateArray()
            .ToDictionary(item => item.GetProperty("number").GetInt32(), item => item.GetProperty("outcome").GetString());
        Assert.Equal("Incorrect", outcomes[4]);
        Assert.Equal("Correct", outcomes[1]);
        AssertCandidateSafe(report.Value);

        await using var scope = fixture.Factory.Services.CreateAsyncScope();
        var scoringDb = scope.ServiceProvider.GetRequiredService<ScoringDbContext>();
        var graded = await scoringDb.GradedAttempts.AsNoTracking().SingleAsync(item => item.Id == attempt.AttemptId, cancellationToken);
        Assert.Equal(1, graded.BandConversionVersion);
        var attemptDb = scope.ServiceProvider.GetRequiredService<AttemptDbContext>();
        var outbox = await attemptDb.OutboxMessages.SingleAsync(item => item.AggregateId == attempt.AttemptId, cancellationToken);
        Assert.NotNull(outbox.ProcessedAtUtc);
        var scoringOutbox = await scoringDb.OutboxMessages.SingleAsync(item => item.AggregateId == attempt.AttemptId, cancellationToken);
        Assert.Equal("AttemptGraded", scoringOutbox.EventType);
    }

    [Fact]
    public async Task ReportPdfJobCompletesAndServeFile()
    {
        var cancellationToken = TestContext.Current.CancellationToken;
        using var client = fixture.CreateClient();
        var attempt = await PostgreSqlApiFixture.CreateStartedAttemptAsync(client, cancellationToken);
        using var submitted = await client.PostAsJsonAsync(
            $"/api/attempts/{attempt.AttemptId}/submit",
            new { idempotencyKey = "scoring-submit-pdf" },
            cancellationToken);
        submitted.EnsureSuccessStatusCode();
        var report = await PollReportAsync(client, attempt.AttemptId, cancellationToken);
        Assert.NotNull(report);

        using var enqueued = await client.PostAsync($"/api/reports/attempts/{attempt.AttemptId}/pdf", null, cancellationToken);
        Assert.Equal(HttpStatusCode.Accepted, enqueued.StatusCode);
        var enqueuedBody = await enqueued.Content.ReadFromJsonAsync<JsonElement>(cancellationToken);
        var jobId = enqueuedBody.GetProperty("jobId").GetGuid();

        var deadline = DateTimeOffset.UtcNow.AddSeconds(30);
        JsonElement job = default;
        while (DateTimeOffset.UtcNow < deadline)
        {
            using var status = await client.GetAsync($"/api/reports/pdf/{jobId}", cancellationToken);
            status.EnsureSuccessStatusCode();
            job = await status.Content.ReadFromJsonAsync<JsonElement>(cancellationToken);
            if (job.GetProperty("status").GetString() == "Completed")
            {
                break;
            }

            await Task.Delay(500, cancellationToken);
        }

        Assert.Equal("Completed", job.GetProperty("status").GetString());
        using var file = await client.GetAsync($"/api/reports/pdf/{jobId}/file", cancellationToken);
        Assert.Equal(HttpStatusCode.OK, file.StatusCode);
        Assert.Equal("application/pdf", file.Content.Headers.ContentType?.MediaType);
        var pdf = await file.Content.ReadAsByteArrayAsync(cancellationToken);
        Assert.True(pdf.Length > 100);
        Assert.StartsWith("%PDF", System.Text.Encoding.ASCII.GetString(pdf, 0, 4));
    }

    private static async Task<JsonElement?> PollReportAsync(HttpClient client, Guid attemptId, CancellationToken cancellationToken)
    {
        var deadline = DateTimeOffset.UtcNow.AddSeconds(30);
        while (DateTimeOffset.UtcNow < deadline)
        {
            using var response = await client.GetAsync($"/api/reports/attempts/{attemptId}", cancellationToken);
            if (response.StatusCode == HttpStatusCode.OK)
            {
                return await response.Content.ReadFromJsonAsync<JsonElement>(cancellationToken);
            }

            await Task.Delay(500, cancellationToken);
        }

        return null;
    }

    private static void AssertCandidateSafe(JsonElement report)
    {
        var serialized = report.GetRawText();
        Assert.DoesNotContain("answerKey", serialized, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain("acceptedAnswers", serialized, StringComparison.OrdinalIgnoreCase);
        Assert.DoesNotContain("correctAnswer", serialized, StringComparison.OrdinalIgnoreCase);
    }

    private static List<Guid> GetReadingQuestions(JsonElement attempt)
    {
        var sections = attempt.GetProperty("snapshot").GetProperty("sections");
        var reading = sections.EnumerateArray().Single(section => section.GetProperty("type").GetString() == "Reading");
        return reading.GetProperty("parts")
            .EnumerateArray()
            .SelectMany(part => part.GetProperty("questionGroups").EnumerateArray())
            .SelectMany(group => group.GetProperty("questions").EnumerateArray())
            .Select(question => question.GetProperty("id").GetGuid())
            .ToList();
    }
}
