using Ielts.Scoring.Domain;
using Xunit;

namespace Ielts.Api.Tests;

public sealed class WritingMarkingTests
{
    private static readonly DateTimeOffset MarkedAt = new(2026, 8, 29, 12, 0, 0, TimeSpan.Zero);

    private static WritingSubmission NewSubmission() => new(
        Guid.NewGuid(),
        Guid.NewGuid(),
        Guid.NewGuid(),
        Guid.NewGuid(),
        Guid.NewGuid(),
        taskNumber: 1,
        essayText: "An essay.",
        wordCount: 2,
        submittedAtUtc: MarkedAt.AddMinutes(-30));

    [Fact]
    public void SubmissionStartsAwaitingAHumanMark()
    {
        var submission = NewSubmission();

        Assert.Equal(WritingMarkingStatus.PendingReview, submission.Status);
        Assert.Null(submission.OverallBand);
        Assert.Null(submission.Mode);
        Assert.Null(submission.MarkedAtUtc);
    }

    [Theory]
    // IELTS reports Writing to the nearest half band: .25 rounds up to .5 and .75 to the whole.
    [InlineData(7.0, 6.5, 6.0, 5.5, 6.5)]   // average 6.25 rounds up
    [InlineData(7.0, 7.0, 6.5, 6.5, 7.0)]   // average 6.75
    [InlineData(6.0, 6.5, 6.0, 5.5, 6.0)]   // average exactly 6.0
    [InlineData(6.0, 6.0, 6.0, 6.0, 6.0)]   // all four the same
    [InlineData(5.0, 5.5, 5.0, 5.0, 5.0)]   // average 5.125 rounds down
    [InlineData(9.0, 9.0, 9.0, 9.0, 9.0)]   // ceiling
    public void CriteriaMarkingDerivesTheOverallBand(
        decimal task,
        decimal coherence,
        decimal lexical,
        decimal grammar,
        decimal expected)
    {
        var submission = NewSubmission();

        submission.MarkByCriteria(task, coherence, lexical, grammar, "Good.", "teacher@example.com", MarkedAt);

        Assert.Equal(WritingMarkingMode.Criteria, submission.Mode);
        Assert.Equal(expected, submission.OverallBand);
        Assert.Equal(task, submission.TaskAchievement);
        Assert.Equal(WritingMarkingStatus.Marked, submission.Status);
        Assert.Equal("teacher@example.com", submission.MarkedBy);
        Assert.Equal(MarkedAt, submission.MarkedAtUtc);
    }

    [Fact]
    public void OverallMarkingRecordsNoCriteriaBreakdown()
    {
        var submission = NewSubmission();

        submission.MarkOverall(7.0m, "Clear position.", "teacher@example.com", MarkedAt);

        Assert.Equal(WritingMarkingMode.Overall, submission.Mode);
        Assert.Equal(7.0m, submission.OverallBand);
        Assert.Null(submission.TaskAchievement);
        Assert.Null(submission.CoherenceCohesion);
        Assert.Null(submission.LexicalResource);
        Assert.Null(submission.GrammaticalRange);
    }

    [Fact]
    public void SwitchingFromCriteriaToOverallClearsTheBreakdown()
    {
        var submission = NewSubmission();
        submission.MarkByCriteria(6.0m, 6.0m, 6.0m, 6.0m, null, "teacher@example.com", MarkedAt);

        submission.MarkOverall(8.0m, null, "teacher@example.com", MarkedAt);

        Assert.Equal(8.0m, submission.OverallBand);
        Assert.Null(submission.TaskAchievement);
    }

    [Theory]
    [InlineData(6.3)]   // not a half-band step
    [InlineData(-0.5)]  // below the scale
    [InlineData(9.5)]   // above the scale
    public void MarkingRejectsABandOutsideTheIeltsScale(decimal band)
    {
        var submission = NewSubmission();

        Assert.Throws<ArgumentOutOfRangeException>(() =>
            submission.MarkOverall(band, null, "teacher@example.com", MarkedAt));
        Assert.Equal(WritingMarkingStatus.PendingReview, submission.Status);
    }

    [Fact]
    public void MarkingRejectsAnInvalidCriterionAndLeavesTheSubmissionUnmarked()
    {
        var submission = NewSubmission();

        Assert.Throws<ArgumentOutOfRangeException>(() =>
            submission.MarkByCriteria(6.0m, 6.0m, 6.0m, 6.3m, null, "teacher@example.com", MarkedAt));
        Assert.Equal(WritingMarkingStatus.PendingReview, submission.Status);
        Assert.Null(submission.OverallBand);
    }

    [Fact]
    public void BlankFeedbackIsStoredAsNullRatherThanWhitespace()
    {
        var submission = NewSubmission();

        submission.MarkOverall(7.0m, "   ", "teacher@example.com", MarkedAt);

        Assert.Null(submission.Feedback);
    }

    [Fact]
    public void AMarkerIsAlwaysRecorded()
    {
        var submission = NewSubmission();

        Assert.Throws<ArgumentException>(() => submission.MarkOverall(7.0m, null, "  ", MarkedAt));
    }

    [Theory]
    [InlineData(6.25, 6.5)]
    [InlineData(6.75, 7.0)]
    [InlineData(6.124, 6.0)]
    [InlineData(6.5, 6.5)]
    public void RoundToHalfBandFollowsTheIeltsRule(decimal average, decimal expected)
    {
        Assert.Equal(expected, WritingSubmission.RoundToHalfBand(average));
    }
}
