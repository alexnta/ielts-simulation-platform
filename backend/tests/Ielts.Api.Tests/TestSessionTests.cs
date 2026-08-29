using Ielts.Attempt.Domain;
using Xunit;

namespace Ielts.Api.Tests;

public sealed class TestSessionTests
{
    private static readonly DateTimeOffset Now = new(2026, 8, 29, 9, 0, 0, TimeSpan.Zero);
    private static readonly string[] ThreeSkills = ["Listening", "Reading", "Writing"];
    private static readonly string[] WritingThenReading = ["Writing", "Reading"];
    private static readonly string[] DuplicateSkill = ["Reading", "reading"];

    private static TestSession NewSession(params string[] sections) =>
        TestSession.Create(Guid.NewGuid(), Guid.NewGuid(), "Candidate", sections, Now);

    [Fact]
    public void ASessionStartsOnItsFirstSection()
    {
        var session = NewSession(ThreeSkills);

        Assert.Equal(TestSessionStatus.InProgress, session.Status);
        Assert.Equal(0, session.CurrentIndex);
        Assert.Equal("Listening", session.CurrentSection);
        Assert.Empty(session.AttemptIds);
    }

    [Fact]
    public void AdvancingWalksTheSectionsInOrderThenCompletes()
    {
        var session = NewSession(ThreeSkills);
        var visited = new List<string>();

        for (var step = 0; step < ThreeSkills.Length; step++)
        {
            visited.Add(session.CurrentSection!);
            session.AttachAttempt(Guid.NewGuid());
            session.Advance(Now.AddMinutes(step + 1));
        }

        Assert.Equal(ThreeSkills, visited);
        Assert.Equal(TestSessionStatus.Completed, session.Status);
        Assert.Null(session.CurrentSection);
        Assert.Equal(3, session.AttemptIds.Count);
        Assert.NotNull(session.CompletedAtUtc);
    }

    [Fact]
    public void AdvancingPastTheEndIsANoOp()
    {
        var session = NewSession("Reading");
        session.AttachAttempt(Guid.NewGuid());
        session.Advance(Now);
        var completedAt = session.CompletedAtUtc;

        session.Advance(Now.AddHours(1));

        Assert.Equal(TestSessionStatus.Completed, session.Status);
        Assert.Equal(completedAt, session.CompletedAtUtc);
        Assert.Single(session.AttemptIds);
    }

    [Fact]
    public void AttachingTwiceForTheSameSectionKeepsTheFirstAttempt()
    {
        var session = NewSession(ThreeSkills);
        var first = Guid.NewGuid();

        session.AttachAttempt(first);
        session.AttachAttempt(Guid.NewGuid());

        Assert.Single(session.AttemptIds);
        Assert.Equal(first, session.AttemptIds[0]);
    }

    [Fact]
    public void ASessionKeepsTheRequestedSectionOrder()
    {
        var session = NewSession("Writing", "Reading");

        Assert.Equal(WritingThenReading, session.SectionOrder);
        Assert.Equal("Writing", session.CurrentSection);
    }

    [Fact]
    public void ASessionNeedsAtLeastOneSection()
    {
        Assert.Throws<ArgumentException>(() =>
            TestSession.Create(Guid.NewGuid(), Guid.NewGuid(), null, [], Now));
    }

    [Fact]
    public void ASkillMayNotAppearTwiceInOneSitting()
    {
        Assert.Throws<ArgumentException>(() =>
            TestSession.Create(Guid.NewGuid(), Guid.NewGuid(), null, DuplicateSkill, Now));
    }
}
