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

    /// <summary>Set when this attempt is one section of a full-test sitting; null for a standalone attempt.</summary>
    public Guid? TestSessionId { get; private set; }

    public void AttachToSession(Guid testSessionId) => TestSessionId = testSessionId;

    public string SnapshotJson { get; private set; } = "{}";

    public AttemptStatus Status { get; private set; }

    public string AnswersJson { get; private set; } = "{}";

    public string ReviewFlagsJson { get; private set; } = "{}";

    public string ClientSequencesJson { get; private set; } = "{}";

    public long LastAcceptedSequence { get; private set; }

    public DateTimeOffset CreatedAt { get; private set; }

    public DateTimeOffset? StartedAtUtc { get; private set; }

    public DateTimeOffset? TargetEndAtUtc { get; private set; }

    public DateTimeOffset? SubmittedAtUtc { get; private set; }

    public string? SubmitIdempotencyKey { get; private set; }

    public string? SubmissionJson { get; private set; }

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

    public MutationAcceptance ApplyMutations(
        string clientInstanceId,
        long sequence,
        IReadOnlyCollection<AnswerMutation> answerMutations,
        IReadOnlyCollection<ReviewMutation> reviewMutations,
        DateTimeOffset now)
    {
        if (Status != AttemptStatus.InProgress || TargetEndAtUtc is not { } targetEndAtUtc || targetEndAtUtc <= now)
        {
            Expire(now);
            return MutationAcceptance.Rejected;
        }

        ArgumentException.ThrowIfNullOrWhiteSpace(clientInstanceId);
        ArgumentOutOfRangeException.ThrowIfNegativeOrZero(sequence);
        var clientSequences = Deserialize<Dictionary<string, long>>(ClientSequencesJson);
        clientSequences.TryGetValue(clientInstanceId, out var lastClientSequence);
        if (sequence < lastClientSequence)
        {
            return MutationAcceptance.Stale;
        }

        if (sequence == lastClientSequence)
        {
            return MutationAcceptance.Duplicate;
        }

        var answers = Deserialize<Dictionary<string, JsonElement>>(AnswersJson);
        foreach (var mutation in answerMutations)
        {
            answers[mutation.QuestionId.ToString()] = mutation.Value.Clone();
        }

        var reviewFlags = Deserialize<Dictionary<string, bool>>(ReviewFlagsJson);
        foreach (var mutation in reviewMutations)
        {
            if (mutation.IsFlagged)
            {
                reviewFlags[mutation.QuestionId.ToString()] = true;
            }
            else
            {
                reviewFlags.Remove(mutation.QuestionId.ToString());
            }
        }

        clientSequences[clientInstanceId] = sequence;
        AnswersJson = JsonSerializer.Serialize(answers);
        ReviewFlagsJson = JsonSerializer.Serialize(reviewFlags);
        ClientSequencesJson = JsonSerializer.Serialize(clientSequences);
        LastAcceptedSequence = Math.Max(LastAcceptedSequence, sequence);
        return MutationAcceptance.Accepted;
    }

    /// <summary>
    /// Applies write-behind buffered state during a flush. These mutations were accepted
    /// before the deadline, so expiry must not drop them. Each client's batch is applied
    /// only when its buffered sequence is strictly newer than the persisted sequence, so
    /// an older flush can never overwrite a newer accepted answer.
    /// </summary>
    public bool ApplyBufferedState(BufferedAttemptState buffered)
    {
        ArgumentNullException.ThrowIfNull(buffered);
        if (Status is AttemptStatus.Created or AttemptStatus.Submitted)
        {
            return false;
        }

        var clientSequences = Deserialize<Dictionary<string, long>>(ClientSequencesJson);
        var answers = Deserialize<Dictionary<string, JsonElement>>(AnswersJson);
        var reviewFlags = Deserialize<Dictionary<string, bool>>(ReviewFlagsJson);
        var changed = false;
        foreach (var (clientInstanceId, sequence) in buffered.ClientSequences)
        {
            clientSequences.TryGetValue(clientInstanceId, out var stored);
            if (sequence <= stored)
            {
                continue;
            }

            changed = true;
            clientSequences[clientInstanceId] = sequence;
            LastAcceptedSequence = Math.Max(LastAcceptedSequence, sequence);
            if (buffered.ClientAnswers.TryGetValue(clientInstanceId, out var clientAnswers))
            {
                foreach (var (questionId, value) in clientAnswers)
                {
                    answers[questionId] = value.Clone();
                }
            }

            if (buffered.ClientReviewFlags.TryGetValue(clientInstanceId, out var clientReviews))
            {
                foreach (var (questionId, flagged) in clientReviews)
                {
                    if (flagged)
                    {
                        reviewFlags[questionId] = true;
                    }
                    else
                    {
                        reviewFlags.Remove(questionId);
                    }
                }
            }
        }

        if (!changed)
        {
            return false;
        }

        AnswersJson = JsonSerializer.Serialize(answers);
        ReviewFlagsJson = JsonSerializer.Serialize(reviewFlags);
        ClientSequencesJson = JsonSerializer.Serialize(clientSequences);
        return true;
    }

    public SubmissionResult Submit(string idempotencyKey, DateTimeOffset now)    {
        ArgumentException.ThrowIfNullOrWhiteSpace(idempotencyKey);
        if (Status == AttemptStatus.Submitted)
        {
            return string.Equals(SubmitIdempotencyKey, idempotencyKey, StringComparison.Ordinal)
                ? SubmissionResult.Duplicate
                : SubmissionResult.Conflict;
        }

        if (Status != AttemptStatus.InProgress || TargetEndAtUtc is not { } targetEndAtUtc || targetEndAtUtc <= now)
        {
            Expire(now);
            return SubmissionResult.Rejected;
        }

        Status = AttemptStatus.Submitted;
        SubmittedAtUtc = now;
        SubmitIdempotencyKey = idempotencyKey;
        SubmissionJson = JsonSerializer.Serialize(new AttemptSubmissionSnapshot(
            1,
            Id,
            ExamId,
            ExamVersionId,
            ContentHash,
            SectionType,
            now,
            Deserialize<Dictionary<string, JsonElement>>(AnswersJson),
            Deserialize<Dictionary<string, bool>>(ReviewFlagsJson),
            LastAcceptedSequence));
        return SubmissionResult.Submitted;
    }

    private static T Deserialize<T>(string json) where T : new() =>
        JsonSerializer.Deserialize<T>(json) ?? new T();
}

public enum MutationAcceptance
{
    Accepted,
    Duplicate,
    Stale,
    Rejected
}

public enum SubmissionResult
{
    Submitted,
    Duplicate,
    Conflict,
    Rejected
}

public sealed record AnswerMutation(Guid QuestionId, JsonElement Value);

public sealed record ReviewMutation(Guid QuestionId, bool IsFlagged);

public sealed record AttemptSubmissionSnapshot(
    int SchemaVersion,
    Guid AttemptId,
    Guid ExamId,
    Guid ExamVersionId,
    string ContentHash,
    string SectionType,
    DateTimeOffset SubmittedAtUtc,
    IReadOnlyDictionary<string, JsonElement> Answers,
    IReadOnlyDictionary<string, bool> ReviewFlags,
    long LastAcceptedSequence);
