using System.Text.Json;
using Ielts.BuildingBlocks.Contracts;

namespace Ielts.Attempt.Domain;

public sealed class Attempt
{
    private Attempt()
    {
    }

    private Attempt(
        Guid id,
        string? candidateName,
        PublishedExamSnapshot snapshot,
        string sectionType,
        DateTimeOffset createdAt)
    {
        Id = id;
        CandidateName = candidateName;
        ExamId = snapshot.ExamId;
        ExamVersionId = snapshot.ExamVersionId;
        ContentHash = snapshot.ContentHash;
        SectionType = sectionType;
        SnapshotJson = JsonSerializer.Serialize(snapshot);
        Status = AttemptStatus.Created;
        CreatedAt = createdAt;
    }

    public Guid Id { get; private set; }

    public string? CandidateName { get; private set; }

    public Guid ExamId { get; private set; }

    public Guid ExamVersionId { get; private set; }

    public string ContentHash { get; private set; } = string.Empty;

    public string SectionType { get; private set; } = string.Empty;

    public string SnapshotJson { get; private set; } = "{}";

    public AttemptStatus Status { get; private set; }

    public string AnswersJson { get; private set; } = "{}";

    public long LastAcceptedSequence { get; private set; }

    public DateTimeOffset CreatedAt { get; private set; }

    public DateTimeOffset? StartedAtUtc { get; private set; }

    public DateTimeOffset? TargetEndAtUtc { get; private set; }

    public DateTimeOffset? SubmittedAtUtc { get; private set; }

    public static Attempt Create(
        string? candidateName,
        PublishedExamSnapshot snapshot,
        string sectionType,
        DateTimeOffset createdAt) =>
        new(Guid.NewGuid(), candidateName, snapshot, sectionType, createdAt);

    public void Start(DateTimeOffset now, int durationSeconds)
    {
        if (Status == AttemptStatus.InProgress)
        {
            return;
        }

        if (Status != AttemptStatus.Created)
        {
            throw new InvalidOperationException("Only a created attempt can start.");
        }

        Status = AttemptStatus.InProgress;
        StartedAtUtc = now;
        TargetEndAtUtc = now.AddSeconds(durationSeconds);
    }

    public void Expire(DateTimeOffset now)
    {
        if (Status == AttemptStatus.InProgress && TargetEndAtUtc is { } targetEndAtUtc && targetEndAtUtc <= now)
        {
            Status = AttemptStatus.Expired;
        }
    }

    public bool AcceptAnswers(long sequence, IReadOnlyDictionary<string, string> answers, DateTimeOffset now)
    {
        if (Status != AttemptStatus.InProgress || TargetEndAtUtc is not { } targetEndAtUtc || targetEndAtUtc <= now)
        {
            Expire(now);
            return false;
        }

        if (sequence <= LastAcceptedSequence)
        {
            return true;
        }

        AnswersJson = JsonSerializer.Serialize(answers);
        LastAcceptedSequence = sequence;
        return true;
    }
}
