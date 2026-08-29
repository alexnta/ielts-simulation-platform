using Ielts.Attempt.Domain;
using Ielts.BuildingBlocks.Contracts;
using Microsoft.EntityFrameworkCore;
using AttemptEntity = Ielts.Attempt.Domain.Attempt;

namespace Ielts.Attempt.Infrastructure;

public sealed record CreateTestSessionCommand(
    Guid ExamId,
    Guid ExamVersionId,
    string? CandidateName,
    IReadOnlyList<string>? Sections);

public sealed record TestSessionView(
    Guid SessionId,
    Guid ExamId,
    Guid ExamVersionId,
    string? CandidateName,
    IReadOnlyList<string> Sections,
    int CurrentIndex,
    string? CurrentSection,
    string Status,
    IReadOnlyList<Guid> AttemptIds,
    Guid? CurrentAttemptId);

/// <summary>
/// Sequences a full-test sitting. Each section is an ordinary attempt with its own deadline and
/// submission, so nothing here changes timer, submit or recovery behaviour.
/// </summary>
public sealed class TestSessionService(
    AttemptDbContext dbContext,
    ICatalogExamSnapshotProvider snapshots,
    TimeProvider timeProvider)
{
    /// <summary>The order a real computer-delivered IELTS sitting runs in.</summary>
    private static readonly string[] DefaultOrder = ["Listening", "Reading", "Writing"];

    public async Task<TestSessionView?> CreateAsync(CreateTestSessionCommand command, CancellationToken cancellationToken)
    {
        ArgumentNullException.ThrowIfNull(command);

        var snapshot = await snapshots.GetPublishedExamSnapshotAsync(command.ExamId, command.ExamVersionId, cancellationToken);
        if (snapshot is null)
        {
            return null;
        }

        var available = snapshot.Sections.Select(section => section.Type).ToList();
        var requested = command.Sections is { Count: > 0 }
            ? command.Sections
            : DefaultOrder.Where(section => available.Contains(section, StringComparer.OrdinalIgnoreCase)).ToList();
        var sections = requested
            .Where(section => available.Contains(section, StringComparer.OrdinalIgnoreCase))
            .ToList();
        if (sections.Count == 0)
        {
            return null;
        }

        var now = timeProvider.GetUtcNow();
        var session = TestSession.Create(command.ExamId, command.ExamVersionId, command.CandidateName, sections, now);
        dbContext.TestSessions.Add(session);

        var attempt = await StartSectionAttemptAsync(session, snapshot, now, cancellationToken);
        session.AttachAttempt(attempt.Id);
        await dbContext.SaveChangesAsync(cancellationToken);
        return Project(session, attempt.Id);
    }

    public async Task<TestSessionView?> GetAsync(Guid sessionId, CancellationToken cancellationToken)
    {
        var session = await dbContext.TestSessions.AsNoTracking()
            .SingleOrDefaultAsync(item => item.Id == sessionId, cancellationToken);
        return session is null ? null : Project(session, CurrentAttemptId(session));
    }

    /// <summary>
    /// Moves the sitting to the next section. The current section must already be finished —
    /// submitted or expired — so a candidate can never skip a section that still accepts answers.
    /// </summary>
    public async Task<TestSessionView?> AdvanceAsync(Guid sessionId, CancellationToken cancellationToken)
    {
        var session = await dbContext.TestSessions.SingleOrDefaultAsync(item => item.Id == sessionId, cancellationToken);
        if (session is null)
        {
            return null;
        }

        if (session.Status == TestSessionStatus.Completed)
        {
            return Project(session, null);
        }

        var now = timeProvider.GetUtcNow();
        var currentAttemptId = CurrentAttemptId(session);
        if (currentAttemptId is { } attemptId)
        {
            var current = await dbContext.Attempts.SingleOrDefaultAsync(item => item.Id == attemptId, cancellationToken);
            if (current is not null)
            {
                current.Expire(now);
                if (current.Status is not (AttemptStatus.Submitted or AttemptStatus.Expired))
                {
                    // Still live: refuse to advance rather than abandoning answers the server accepted.
                    return Project(session, currentAttemptId);
                }
            }
        }

        session.Advance(now);
        if (session.Status == TestSessionStatus.Completed)
        {
            await dbContext.SaveChangesAsync(cancellationToken);
            return Project(session, null);
        }

        var snapshot = await snapshots.GetPublishedExamSnapshotAsync(session.ExamId, session.ExamVersionId, cancellationToken);
        if (snapshot is null)
        {
            return Project(session, null);
        }

        var next = await StartSectionAttemptAsync(session, snapshot, now, cancellationToken);
        session.AttachAttempt(next.Id);
        await dbContext.SaveChangesAsync(cancellationToken);
        return Project(session, next.Id);
    }

    private async Task<AttemptEntity> StartSectionAttemptAsync(
        TestSession session,
        PublishedExamSnapshot snapshot,
        DateTimeOffset now,
        CancellationToken cancellationToken)
    {
        var sectionType = session.CurrentSection
            ?? throw new InvalidOperationException("The session has no section left to start.");
        var section = snapshot.Sections.Single(item =>
            string.Equals(item.Type, sectionType, StringComparison.OrdinalIgnoreCase));

        var attempt = AttemptEntity.Create(session.CandidateName, snapshot, section.Type, now);
        attempt.AttachToSession(session.Id);
        attempt.Start(now, section.DurationSeconds);
        dbContext.Attempts.Add(attempt);
        await Task.CompletedTask;
        return attempt;
    }

    private static Guid? CurrentAttemptId(TestSession session)
    {
        var ids = session.AttemptIds;
        return session.CurrentIndex < ids.Count ? ids[session.CurrentIndex] : null;
    }

    private static TestSessionView Project(TestSession session, Guid? currentAttemptId) => new(
        session.Id,
        session.ExamId,
        session.ExamVersionId,
        session.CandidateName,
        session.SectionOrder,
        session.CurrentIndex,
        session.CurrentSection,
        session.Status.ToString(),
        session.AttemptIds,
        currentAttemptId);
}
