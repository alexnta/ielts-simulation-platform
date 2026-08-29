using System.Text.Json;

namespace Ielts.Attempt.Domain;

public enum TestSessionStatus
{
    InProgress = 1,
    Completed = 2
}

/// <summary>
/// An ordered run of section attempts — Listening, then Reading, then Writing — taken back to
/// back as one sitting.
/// </summary>
/// <remarks>
/// A session deliberately owns no timer and no answer state. Each section remains a normal
/// <see cref="Attempt"/> with its own server-authoritative deadline, submission snapshot and
/// grading, so full-test mode adds sequencing without changing attempt, timer or submit
/// semantics. The session only records which section comes next.
/// </remarks>
public sealed class TestSession
{
    private TestSession()
    {
    }

    private TestSession(
        Guid id,
        Guid examId,
        Guid examVersionId,
        string? candidateName,
        IReadOnlyList<string> sectionOrder,
        DateTimeOffset createdAt)
    {
        Id = id;
        ExamId = examId;
        ExamVersionId = examVersionId;
        CandidateName = candidateName;
        SectionOrderJson = JsonSerializer.Serialize(sectionOrder);
        AttemptIdsJson = JsonSerializer.Serialize(Array.Empty<Guid>());
        CurrentIndex = 0;
        Status = TestSessionStatus.InProgress;
        CreatedAt = createdAt;
    }

    public Guid Id { get; private set; }

    public Guid ExamId { get; private set; }

    public Guid ExamVersionId { get; private set; }

    public string? CandidateName { get; private set; }

    public string SectionOrderJson { get; private set; } = "[]";

    public string AttemptIdsJson { get; private set; } = "[]";

    public int CurrentIndex { get; private set; }

    public TestSessionStatus Status { get; private set; }

    public DateTimeOffset CreatedAt { get; private set; }

    public DateTimeOffset? CompletedAtUtc { get; private set; }

    public IReadOnlyList<string> SectionOrder =>
        JsonSerializer.Deserialize<List<string>>(SectionOrderJson) ?? [];

    public IReadOnlyList<Guid> AttemptIds =>
        JsonSerializer.Deserialize<List<Guid>>(AttemptIdsJson) ?? [];

    public string? CurrentSection =>
        CurrentIndex < SectionOrder.Count ? SectionOrder[CurrentIndex] : null;

    public static TestSession Create(
        Guid examId,
        Guid examVersionId,
        string? candidateName,
        IReadOnlyList<string> sectionOrder,
        DateTimeOffset createdAt)
    {
        ArgumentNullException.ThrowIfNull(sectionOrder);
        if (sectionOrder.Count == 0)
        {
            throw new ArgumentException("A test session needs at least one section.", nameof(sectionOrder));
        }

        if (sectionOrder.Distinct(StringComparer.OrdinalIgnoreCase).Count() != sectionOrder.Count)
        {
            throw new ArgumentException("A section may appear only once in a session.", nameof(sectionOrder));
        }

        return new TestSession(Guid.NewGuid(), examId, examVersionId, candidateName, sectionOrder, createdAt);
    }

    /// <summary>Records the attempt created for the current section.</summary>
    public void AttachAttempt(Guid attemptId)
    {
        var ids = AttemptIds.ToList();
        if (ids.Count > CurrentIndex)
        {
            return;
        }

        ids.Add(attemptId);
        AttemptIdsJson = JsonSerializer.Serialize(ids);
    }

    /// <summary>Moves to the next section, completing the session after the last one.</summary>
    public void Advance(DateTimeOffset now)
    {
        if (Status == TestSessionStatus.Completed)
        {
            return;
        }

        CurrentIndex++;
        if (CurrentIndex >= SectionOrder.Count)
        {
            CurrentIndex = SectionOrder.Count;
            Status = TestSessionStatus.Completed;
            CompletedAtUtc = now;
        }
    }
}
