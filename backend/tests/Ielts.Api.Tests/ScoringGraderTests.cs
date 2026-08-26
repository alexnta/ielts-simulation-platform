using System.Text.Json;
using Ielts.BuildingBlocks.Contracts;
using Ielts.Scoring.Domain;
using Xunit;

namespace Ielts.Api.Tests;

public sealed class ScoringGraderTests
{
    private static readonly DateTimeOffset GradedAt = new(2026, 1, 1, 0, 0, 0, TimeSpan.Zero);

    [Fact]
    public void NormalizeTrimsLowercasesAndCollapsesWhitespace()
    {
        Assert.Equal("fresh food", ObjectiveGrader.Normalize("  Fresh   FOOD "));
    }

    [Fact]
    public void GradeCountsCorrectAlternateUnansweredAndManual()
    {
        var answers = new Dictionary<string, JsonElement>
        {
            ["11111111-1111-1111-1111-111111111111"] = JsonSerializer.SerializeToElement("False"),
            ["11111111-1111-1111-1111-111111111112"] = JsonSerializer.SerializeToElement("wrong"),
            ["11111111-1111-1111-1111-111111111114"] = JsonSerializer.SerializeToElement("fresh   FOOD")
        };
        var submission = new AttemptSubmissionSnapshotV1(
            1,
            Guid.NewGuid(),
            Guid.NewGuid(),
            Guid.NewGuid(),
            "hash",
            "Reading",
            GradedAt,
            answers,
            new Dictionary<string, bool>(),
            3);
        var keys = new[]
        {
            Key("11111111-1111-1111-1111-111111111111", 1, "TrueFalseNotGiven", "False"),
            Key("11111111-1111-1111-1111-111111111112", 2, "MultipleChoice", "resources"),
            RawKey("11111111-1111-1111-1111-111111111113", 3, "GapFill", """{"schemaVersion":1,"acceptedAnswers":["food","fresh food"]}"""),
            RawKey("11111111-1111-1111-1111-111111111114", 4, "GapFill", """{"schemaVersion":1,"acceptedAnswers":["food","fresh food"]}"""),
            RawKey("11111111-1111-1111-1111-111111111115", 5, "Essay", """{"schemaVersion":1,"evaluation":"manual"}""")
        };

        var result = ObjectiveGrader.Grade(submission, keys, BandConversionTable.V1, GradedAt);

        Assert.Equal(2, result.CorrectCount);
        Assert.Equal(4, result.ObjectiveQuestionCount);
        Assert.Equal(3, result.AnsweredCount);
        Assert.Equal(5, result.Questions.Count);
        Assert.Equal("Unanswered", result.Questions.Single(item => item.Number == 3).Outcome);
        Assert.Equal("PendingManual", result.Questions.Single(item => item.Number == 5).Outcome);
        Assert.True(result.IsBandProvisional);
    }

    [Fact]
    public void GradeWritingOnlyAttemptHasNoBand()
    {
        var submission = new AttemptSubmissionSnapshotV1(
            1,
            Guid.NewGuid(),
            Guid.NewGuid(),
            Guid.NewGuid(),
            "hash",
            "Writing",
            GradedAt,
            new Dictionary<string, JsonElement> { ["22222222-2222-2222-2222-222222222221"] = JsonSerializer.SerializeToElement("essay text") },
            new Dictionary<string, bool>(),
            1);
        var keys = new[]
        {
            new CatalogQuestionAnswerKeyV1(
                Guid.Parse("22222222-2222-2222-2222-222222222221"),
                "Writing",
                1,
                "Essay",
                """{"schemaVersion":1,"evaluation":"manual"}""")
        };

        var result = ObjectiveGrader.Grade(submission, keys, BandConversionTable.V1, GradedAt);

        Assert.Equal(0, result.ObjectiveQuestionCount);
        Assert.Null(result.Band);
        Assert.Equal("PendingManual", result.Questions.Single().Outcome);
    }

    [Fact]
    public void BandConversionMapsFractionsToProvisionalBands()
    {
        var table = BandConversionTable.V1;

        Assert.True(table.TryConvert(39, 40, out var nine));
        Assert.Equal(9.0m, nine);
        Assert.True(table.TryConvert(30, 40, out var seven));
        Assert.Equal(7.0m, seven);
        Assert.True(table.TryConvert(2, 41, out var minimum));
        Assert.Equal(2.5m, minimum);
        Assert.True(table.TryConvert(0, 40, out var zero));
        Assert.Equal(0m, zero);
        Assert.True(table.IsProvisional);
        Assert.Equal(1, table.Version);
    }

    private static CatalogQuestionAnswerKeyV1 Key(string questionId, int number, string type, string rawAnswer) =>
        RawKey(questionId, number, type, $$"""{"schemaVersion":1,"acceptedAnswers":["{{rawAnswer}}"]}""");

    private static CatalogQuestionAnswerKeyV1 RawKey(string questionId, int number, string type, string answerKeyJson) =>
        new(Guid.Parse(questionId), "Reading", number, type, answerKeyJson);
}
