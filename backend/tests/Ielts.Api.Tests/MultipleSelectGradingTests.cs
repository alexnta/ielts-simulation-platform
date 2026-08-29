using System.Text.Json;
using Ielts.BuildingBlocks.Contracts;
using Ielts.Scoring.Domain;
using Xunit;

namespace Ielts.Api.Tests;

public sealed class MultipleSelectGradingTests
{
    private static readonly DateTimeOffset GradedAt = new(2026, 8, 29, 0, 0, 0, TimeSpan.Zero);
    private static readonly Guid QuestionId = Guid.Parse("33333333-3333-3333-3333-333333333331");
    private static readonly string[] CorrectPair = ["C", "D"];
    private static readonly string[] ReversedPair = ["D", "C"];
    private static readonly string[] PaddedPair = [" c ", "D"];
    private static readonly string[] OtherPair = ["A", "B"];
    private static readonly string[] MixedPair = ["A", "D"];

    /// <summary>A "Choose TWO letters" question whose one correct set is C and D.</summary>
    private static CatalogQuestionAnswerKeyV1 ChooseTwo(string answerKeyJson =
        """{"schemaVersion":1,"acceptedAnswers":[["C","D"]]}""") =>
        new(QuestionId, "Reading", 21, "MultipleSelect", answerKeyJson);

    private static GradedQuestionOutcomeV1 GradeSelection(object? selected, string? keyJson = null)
    {
        var answers = new Dictionary<string, JsonElement>();
        if (selected is not null)
        {
            answers[QuestionId.ToString()] = JsonSerializer.SerializeToElement(selected);
        }

        var submission = new AttemptSubmissionSnapshotV1(
            1, Guid.NewGuid(), Guid.NewGuid(), Guid.NewGuid(), "hash", "Reading",
            GradedAt, answers, new Dictionary<string, bool>(), 1);
        var key = keyJson is null ? ChooseTwo() : ChooseTwo(keyJson);
        return ObjectiveGrader.Grade(submission, [key], BandConversionTable.V1, GradedAt).Questions.Single();
    }

    [Fact]
    public void TheCorrectPairIsAcceptedInEitherOrder()
    {
        // "IN EITHER ORDER" on the answer sheet: the candidate picks a set, not a sequence.
        Assert.Equal("Correct", GradeSelection(CorrectPair).Outcome);
        Assert.Equal("Correct", GradeSelection(ReversedPair).Outcome);
    }

    [Theory]
    [InlineData("C", "E")]        // one wrong
    [InlineData("A", "B")]        // both wrong
    [InlineData("C")]             // too few
    [InlineData("C", "D", "E")]   // too many
    [InlineData("C", "C")]        // the same option twice
    public void AnythingOtherThanTheExactSetIsWrong(params string[] selected)
    {
        Assert.Equal("Incorrect", GradeSelection(selected).Outcome);
    }

    [Fact]
    public void NoSelectionCountsAsUnansweredRatherThanWrong()
    {
        Assert.Equal("Unanswered", GradeSelection(Array.Empty<string>()).Outcome);
        Assert.Equal("Unanswered", GradeSelection(null).Outcome);
    }

    [Fact]
    public void ASingleStringIsNotAValidMultipleSelectAnswer()
    {
        // A list question answered with one value is wrong, not a crash.
        Assert.Equal("Incorrect", GradeSelection("C").Outcome);
    }

    [Fact]
    public void SelectionsAreNormalisedLikeEveryOtherAnswer()
    {
        Assert.Equal("Correct", GradeSelection(PaddedPair).Outcome);
    }

    [Fact]
    public void AKeyMayAcceptMoreThanOneCombination()
    {
        const string twoWays = """{"schemaVersion":1,"acceptedAnswers":[["A","B"],["C","D"]]}""";

        Assert.Equal("Correct", GradeSelection(OtherPair, twoWays).Outcome);
        Assert.Equal("Correct", GradeSelection(ReversedPair, twoWays).Outcome);
        Assert.Equal("Incorrect", GradeSelection(MixedPair, twoWays).Outcome);
    }

    [Fact]
    public void AMultipleSelectQuestionCountsTowardsTheBand()
    {
        var result = ObjectiveGrader.Grade(
            new AttemptSubmissionSnapshotV1(
                1, Guid.NewGuid(), Guid.NewGuid(), Guid.NewGuid(), "hash", "Reading", GradedAt,
                new Dictionary<string, JsonElement>
                {
                    [QuestionId.ToString()] = JsonSerializer.SerializeToElement(CorrectPair)
                },
                new Dictionary<string, bool>(),
                1),
            [ChooseTwo()],
            BandConversionTable.V1,
            GradedAt);

        Assert.Equal(1, result.CorrectCount);
        Assert.Equal(1, result.ObjectiveQuestionCount);
        Assert.Equal(1, result.AnsweredCount);
    }
}
