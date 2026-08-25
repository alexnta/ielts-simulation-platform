using System.Text.Json;
using Ielts.Attempt.Domain;
using Ielts.BuildingBlocks.Contracts;
using Xunit;
using AttemptEntity = Ielts.Attempt.Domain.Attempt;

namespace Ielts.Api.Tests;

public sealed class AttemptStateTests
{
    private static readonly DateTimeOffset StartTime = new(2026, 8, 25, 12, 0, 0, TimeSpan.Zero);

    [Fact]
    public void MutationsAreAcceptedDuplicateAndStalePerClient()
    {
        var attempt = CreateStartedAttempt();
        var answer = Answer("first response");

        var accepted = attempt.ApplyMutations("browser-a", 2, [answer], [], StartTime.AddMinutes(1));
        var duplicate = attempt.ApplyMutations("browser-a", 2, [answer], [], StartTime.AddMinutes(2));
        var stale = attempt.ApplyMutations("browser-a", 1, [answer], [], StartTime.AddMinutes(3));

        Assert.Equal(MutationAcceptance.Accepted, accepted);
        Assert.Equal(MutationAcceptance.Duplicate, duplicate);
        Assert.Equal(MutationAcceptance.Stale, stale);
        Assert.Equal(2, attempt.LastAcceptedSequence);
    }

    [Fact]
    public void MutationAtDeadlineExpiresAttempt()
    {
        var attempt = CreateStartedAttempt(durationSeconds: 60);

        var result = attempt.ApplyMutations("browser-a", 1, [Answer("late")], [], StartTime.AddMinutes(1));

        Assert.Equal(MutationAcceptance.Rejected, result);
        Assert.Equal(AttemptStatus.Expired, attempt.Status);
    }

    [Fact]
    public void SubmitCreatesOneImmutableSnapshotAndIsIdempotent()
    {
        var attempt = CreateStartedAttempt();
        attempt.ApplyMutations(
            "browser-a",
            1,
            [Answer("submitted response")],
            [new ReviewMutation(QuestionId, true)],
            StartTime.AddMinutes(1));

        var submitted = attempt.Submit("submit-key-1", StartTime.AddMinutes(2));
        var duplicate = attempt.Submit("submit-key-1", StartTime.AddMinutes(3));
        var conflict = attempt.Submit("submit-key-2", StartTime.AddMinutes(3));

        Assert.Equal(SubmissionResult.Submitted, submitted);
        Assert.Equal(SubmissionResult.Duplicate, duplicate);
        Assert.Equal(SubmissionResult.Conflict, conflict);
        Assert.Equal(AttemptStatus.Submitted, attempt.Status);
        Assert.Contains("submitted response", attempt.SubmissionJson, StringComparison.Ordinal);
        Assert.Contains(QuestionId.ToString(), attempt.SubmissionJson, StringComparison.Ordinal);
    }

    private static readonly Guid QuestionId = Guid.Parse("60000000-0000-0000-0000-000000000099");

    private static AttemptEntity CreateStartedAttempt(int durationSeconds = 3600)
    {
        var snapshot = new PublishedExamSnapshot(
            1,
            Guid.Parse("10000000-0000-0000-0000-000000000099"),
            "TEST",
            "Test Exam",
            Guid.Parse("20000000-0000-0000-0000-000000000099"),
            1,
            new string('A', 64),
            []);
        var attempt = AttemptEntity.Create("Candidate", snapshot, "Reading", StartTime);
        attempt.Start(StartTime, durationSeconds);
        return attempt;
    }

    private static AnswerMutation Answer(string value)
    {
        using var document = JsonDocument.Parse(JsonSerializer.Serialize(value));
        return new AnswerMutation(QuestionId, document.RootElement.Clone());
    }
}
