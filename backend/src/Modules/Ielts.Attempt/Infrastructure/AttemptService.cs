using System.Text.Json;
using Ielts.Attempt.Domain;
using Ielts.BuildingBlocks.Contracts;
using Ielts.BuildingBlocks.Outbox;
using Microsoft.EntityFrameworkCore;
using StackExchange.Redis;
using AttemptEntity = Ielts.Attempt.Domain.Attempt;

namespace Ielts.Attempt.Infrastructure;

public sealed class AttemptService(
    AttemptDbContext dbContext,
    ICatalogExamSnapshotProvider catalog,
    AttemptRedisBuffer? redisBuffer,
    AttemptBufferFlusher bufferFlusher,
    OutboxSignal outboxSignal,
    TimeProvider timeProvider)
{
    public async Task<AttemptView?> CreateAsync(
        CreateAttemptCommand command,
        CancellationToken cancellationToken)
    {
        var snapshot = await catalog.GetPublishedExamSnapshotAsync(
            command.ExamId,
            command.ExamVersionId,
            cancellationToken);
        if (snapshot is null)
        {
            return null;
        }

        var sectionType = string.IsNullOrWhiteSpace(command.SectionType) ? snapshot.Sections[0].Type : command.SectionType.Trim();
        if (!snapshot.Sections.Any(section => string.Equals(section.Type, sectionType, StringComparison.OrdinalIgnoreCase)))
        {
            return null;
        }

        var attempt = AttemptEntity.Create(command.CandidateName, snapshot, sectionType, timeProvider.GetUtcNow());
        dbContext.Attempts.Add(attempt);
        await dbContext.SaveChangesAsync(cancellationToken);
        return ToView(attempt, snapshot);
    }

    public async Task<AttemptView?> StartAsync(Guid attemptId, CancellationToken cancellationToken)
    {
        var attempt = await dbContext.Attempts.SingleOrDefaultAsync(item => item.Id == attemptId, cancellationToken);
        if (attempt is null)
        {
            return null;
        }

        var snapshot = JsonSerializer.Deserialize<PublishedExamSnapshot>(attempt.SnapshotJson)
            ?? throw new InvalidOperationException("Attempt snapshot is invalid.");
        if (snapshot.Sections.Count == 0)
        {
            throw new InvalidOperationException("Attempt snapshot has no sections.");
        }

        var section = snapshot.Sections.SingleOrDefault(item =>
            string.Equals(item.Type, attempt.SectionType, StringComparison.OrdinalIgnoreCase))
            ?? throw new InvalidOperationException("Attempt section is not present in the snapshot.");
        attempt.Start(timeProvider.GetUtcNow(), section.DurationSeconds);
        await dbContext.SaveChangesAsync(cancellationToken);
        return ToView(attempt, snapshot);
    }

    public async Task<AttemptView?> GetAsync(Guid attemptId, CancellationToken cancellationToken)
    {
        var attempt = await dbContext.Attempts.SingleOrDefaultAsync(item => item.Id == attemptId, cancellationToken);
        if (attempt is null)
        {
            return null;
        }

        var snapshot = JsonSerializer.Deserialize<PublishedExamSnapshot>(attempt.SnapshotJson)
            ?? throw new InvalidOperationException("Attempt snapshot is invalid.");
        var view = ToView(attempt, snapshot);
        return await TryOverlayBufferedStateAsync(attempt, view, cancellationToken) ?? view;
    }

    public async Task<AnswerBatchResult?> SaveAnswersAsync(
        Guid attemptId,
        SaveAnswersCommand command,
        CancellationToken cancellationToken)
    {
        var bufferedResult = await TrySaveThroughBufferAsync(attemptId, command, cancellationToken);
        if (bufferedResult is not null)
        {
            return bufferedResult;
        }

        await using var transaction = await dbContext.Database.BeginTransactionAsync(cancellationToken);
        var attempt = await dbContext.Attempts
            .FromSqlInterpolated($"SELECT * FROM attempt.attempts WHERE \"Id\" = {attemptId} FOR UPDATE")
            .SingleOrDefaultAsync(cancellationToken);
        if (attempt is null)
        {
            return null;
        }

        var snapshot = JsonSerializer.Deserialize<PublishedExamSnapshot>(attempt.SnapshotJson)
            ?? throw new InvalidOperationException("Attempt snapshot is invalid.");
        ValidateMutations(attempt, snapshot, command);
        var acceptance = attempt.ApplyMutations(
            command.ClientInstanceId,
            command.Sequence,
            command.AnswerMutations,
            command.ReviewMutations,
            timeProvider.GetUtcNow());
        await dbContext.SaveChangesAsync(cancellationToken);
        await transaction.CommitAsync(cancellationToken);
        return new AnswerBatchResult(
            acceptance == MutationAcceptance.Accepted,
            acceptance.ToString(),
            attempt.Status.ToString(),
            attempt.LastAcceptedSequence);
    }

    public async Task<SubmitAttemptResult?> SubmitAsync(
        Guid attemptId,
        SubmitAttemptCommand command,
        CancellationToken cancellationToken)
    {
        // Drain the write-behind buffer first so the immutable submission snapshot
        // includes every accepted mutation.
        await bufferFlusher.FlushAttemptAsync(attemptId, cancellationToken);
        await using var transaction = await dbContext.Database.BeginTransactionAsync(cancellationToken);
        var attempt = await dbContext.Attempts
            .FromSqlInterpolated($"SELECT * FROM attempt.attempts WHERE \"Id\" = {attemptId} FOR UPDATE")
            .SingleOrDefaultAsync(cancellationToken);
        if (attempt is null)
        {
            return null;
        }

        var now = timeProvider.GetUtcNow();
        var submissionResult = attempt.Submit(command.IdempotencyKey, now);
        if (submissionResult == SubmissionResult.Submitted)
        {
            var eventId = Guid.NewGuid();
            var integrationEvent = new AttemptSubmittedEventV1(
                eventId,
                "AttemptSubmitted",
                1,
                now,
                attempt.Id,
                eventId,
                attempt.Id,
                attempt.SubmissionJson ?? throw new InvalidOperationException("Submission snapshot was not created."));
            dbContext.OutboxMessages.Add(new AttemptOutboxMessage(
                eventId,
                integrationEvent.EventType,
                integrationEvent.SchemaVersion,
                attempt.Id,
                now,
                JsonSerializer.Serialize(integrationEvent),
                correlationId: eventId.ToString(),
                causationId: eventId.ToString()));
        }

        await dbContext.SaveChangesAsync(cancellationToken);
        await transaction.CommitAsync(cancellationToken);
        // Grade as soon as the submission is durable, rather than at the next idle poll.
        outboxSignal.Notify(AttemptOutboxStore.StoreKey);
        return new SubmitAttemptResult(
            submissionResult.ToString(),
            attempt.Status.ToString(),
            attempt.SubmittedAtUtc,
            attempt.LastAcceptedSequence);
    }

    private AttemptView ToView(AttemptEntity attempt, PublishedExamSnapshot snapshot)
    {
        var now = timeProvider.GetUtcNow();
        if (attempt.Status == AttemptStatus.InProgress && attempt.TargetEndAtUtc is { } targetEndAtUtc && targetEndAtUtc <= now)
        {
            attempt.Expire(now);
            dbContext.SaveChanges();
        }

        return new AttemptView(
            attempt.Id,
            attempt.CandidateName,
            attempt.Status.ToString(),
            attempt.ExamId,
            attempt.ExamVersionId,
            attempt.ContentHash,
            attempt.SectionType,
            now,
            attempt.StartedAtUtc,
            attempt.TargetEndAtUtc,
            snapshot,
            JsonSerializer.Deserialize<Dictionary<string, JsonElement>>(attempt.AnswersJson) ?? new Dictionary<string, JsonElement>(),
            JsonSerializer.Deserialize<Dictionary<string, bool>>(attempt.ReviewFlagsJson) ?? new Dictionary<string, bool>(),
            attempt.LastAcceptedSequence);
    }

    /// <summary>
    /// Write-behind path: validate against the immutable snapshot, enforce per-client
    /// sequence monotonicity against the Redis latest state, and acknowledge acceptance
    /// into the durable buffer. Returns null when buffering is unavailable so the caller
    /// falls back to the transactional PostgreSQL path.
    /// </summary>
    private async Task<AnswerBatchResult?> TrySaveThroughBufferAsync(
        Guid attemptId,
        SaveAnswersCommand command,
        CancellationToken cancellationToken)
    {
        if (redisBuffer is null || !await redisBuffer.IsAvailableAsync())
        {
            return null;
        }

        try
        {
            var attempt = await dbContext.Attempts.AsNoTracking().SingleOrDefaultAsync(item => item.Id == attemptId, cancellationToken);
            if (attempt is null)
            {
                return null;
            }

            var snapshot = JsonSerializer.Deserialize<PublishedExamSnapshot>(attempt.SnapshotJson)
                ?? throw new InvalidOperationException("Attempt snapshot is invalid.");
            ValidateMutations(attempt, snapshot, command);
            if (attempt.Status != AttemptStatus.InProgress || attempt.TargetEndAtUtc is not { } targetEndAtUtc || targetEndAtUtc <= timeProvider.GetUtcNow())
            {
                return new AnswerBatchResult(false, "Rejected", attempt.Status.ToString(), attempt.LastAcceptedSequence);
            }

            var bufferedSequence = await redisBuffer.GetClientSequenceAsync(attemptId, command.ClientInstanceId);
            if (command.Sequence < bufferedSequence)
            {
                return new AnswerBatchResult(false, "Stale", attempt.Status.ToString(), attempt.LastAcceptedSequence);
            }

            if (command.Sequence == bufferedSequence)
            {
                return new AnswerBatchResult(false, "Duplicate", attempt.Status.ToString(), attempt.LastAcceptedSequence);
            }

            await redisBuffer.BufferMutationsAsync(
                attemptId,
                command.ClientInstanceId,
                command.Sequence,
                command.AnswerMutations.ToDictionary(mutation => mutation.QuestionId.ToString(), mutation => mutation.Value),
                command.ReviewMutations.ToDictionary(mutation => mutation.QuestionId.ToString(), mutation => mutation.IsFlagged));
            return new AnswerBatchResult(true, "Accepted", attempt.Status.ToString(), Math.Max(attempt.LastAcceptedSequence, command.Sequence), "Buffered");
        }
        catch (Exception exception) when (exception is RedisException or RedisTimeoutException or RedisConnectionException)
        {
            return null;
        }
    }

    private async Task<AttemptView?> TryOverlayBufferedStateAsync(
        AttemptEntity attempt,
        AttemptView view,
        CancellationToken cancellationToken)
    {
        if (redisBuffer is null || attempt.Status != AttemptStatus.InProgress || !await redisBuffer.IsAvailableAsync())
        {
            return null;
        }

        try
        {
            var state = await redisBuffer.GetLatestStateAsync(attempt.Id);
            if (state is null)
            {
                return null;
            }

            var answers = view.Answers.ToDictionary(entry => entry.Key, entry => entry.Value);
            var reviewFlags = view.ReviewFlags.ToDictionary(entry => entry.Key, entry => entry.Value);
            var persisted = JsonSerializer.Deserialize<Dictionary<string, long>>(attempt.ClientSequencesJson) ?? new Dictionary<string, long>();
            var overlaid = false;
            foreach (var (clientInstanceId, sequence) in state.ClientSequences)
            {
                persisted.TryGetValue(clientInstanceId, out var stored);
                if (sequence <= stored)
                {
                    continue;
                }

                overlaid = true;
                if (state.ClientAnswers.TryGetValue(clientInstanceId, out var clientAnswers))
                {
                    foreach (var (questionId, value) in clientAnswers)
                    {
                        answers[questionId] = value;
                    }
                }

                if (state.ClientReviewFlags.TryGetValue(clientInstanceId, out var clientReviews))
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

            if (!overlaid)
            {
                return null;
            }

            return view with { Answers = answers, ReviewFlags = reviewFlags, LastAcceptedSequence = Math.Max(view.LastAcceptedSequence, state.ClientSequences.Values.DefaultIfEmpty(0).Max()) };
        }
        catch (Exception exception) when (exception is RedisException or RedisTimeoutException or RedisConnectionException)
        {
            return null;
        }
    }

    private static void ValidateMutations(
        AttemptEntity attempt,
        PublishedExamSnapshot snapshot,
        SaveAnswersCommand command)
    {
        if (string.IsNullOrWhiteSpace(command.ClientInstanceId) || command.ClientInstanceId.Length > 128)
        {
            throw new ArgumentException("Client instance ID must contain 1-128 characters.");
        }

        if (command.Sequence <= 0)
        {
            throw new ArgumentOutOfRangeException(nameof(command), "Sequence must be positive.");
        }

        var section = snapshot.Sections.Single(item =>
            string.Equals(item.Type, attempt.SectionType, StringComparison.OrdinalIgnoreCase));
        var questions = section.Parts
            .SelectMany(part => part.QuestionGroups)
            .SelectMany(group => group.Questions)
            .ToDictionary(question => question.Id);
        if (HasDuplicateQuestionIds(command.AnswerMutations.Select(mutation => mutation.QuestionId)) ||
            HasDuplicateQuestionIds(command.ReviewMutations.Select(mutation => mutation.QuestionId)))
        {
            throw new ArgumentException("A question can occur only once per mutation type in a batch.");
        }

        foreach (var mutation in command.AnswerMutations)
        {
            if (!questions.TryGetValue(mutation.QuestionId, out var question))
            {
                throw new ArgumentException($"Question {mutation.QuestionId} is not part of the attempt section.");
            }

            ValidateAnswerValue(question.Type, mutation.Value);
        }

        foreach (var mutation in command.ReviewMutations)
        {
            if (!questions.ContainsKey(mutation.QuestionId))
            {
                throw new ArgumentException($"Question {mutation.QuestionId} is not part of the attempt section.");
            }
        }
    }

    private static void ValidateAnswerValue(string questionType, JsonElement value)
    {
        var valid = questionType switch
        {
            "MultipleSelect" => value.ValueKind == JsonValueKind.Array &&
                value.EnumerateArray().All(item => item.ValueKind == JsonValueKind.String),
            _ => value.ValueKind == JsonValueKind.String
        };
        if (!valid)
        {
            throw new ArgumentException($"Answer value is invalid for question type {questionType}.");
        }
    }

    private static bool HasDuplicateQuestionIds(IEnumerable<Guid> questionIds)
    {
        var ids = questionIds.ToList();
        return ids.Count != ids.Distinct().Count();
    }
}

public sealed record CreateAttemptCommand(Guid ExamId, Guid ExamVersionId, string? CandidateName, string? SectionType);

public sealed record SaveAnswersCommand(
    string ClientInstanceId,
    long Sequence,
    IReadOnlyCollection<AnswerMutation> AnswerMutations,
    IReadOnlyCollection<ReviewMutation> ReviewMutations);

/// <summary>
/// DurableState distinguishes an acknowledgment into the Redis write-behind buffer
/// ("Buffered") from a committed PostgreSQL write ("Persisted").
/// </summary>
public sealed record AnswerBatchResult(
    bool Accepted,
    string Outcome,
    string Status,
    long AcceptedSequence,
    string DurableState = "Persisted");

public sealed record SubmitAttemptCommand(string IdempotencyKey);

public sealed record SubmitAttemptResult(
    string Outcome,
    string Status,
    DateTimeOffset? SubmittedAtUtc,
    long AcceptedSequence);

public sealed record AttemptView(
    Guid AttemptId,
    string? CandidateName,
    string Status,
    Guid ExamId,
    Guid ExamVersionId,
    string ContentHash,
    string SectionType,
    DateTimeOffset ServerNowUtc,
    DateTimeOffset? StartedAtUtc,
    DateTimeOffset? TargetEndAtUtc,
    PublishedExamSnapshot Snapshot,
    IReadOnlyDictionary<string, JsonElement> Answers,
    IReadOnlyDictionary<string, bool> ReviewFlags,
    long LastAcceptedSequence);
