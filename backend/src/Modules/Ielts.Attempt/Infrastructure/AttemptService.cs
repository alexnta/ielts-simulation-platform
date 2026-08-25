using System.Text.Json;
using Ielts.Attempt.Domain;
using Ielts.BuildingBlocks.Contracts;
using Microsoft.EntityFrameworkCore;
using AttemptEntity = Ielts.Attempt.Domain.Attempt;

namespace Ielts.Attempt.Infrastructure;

public sealed class AttemptService(
    AttemptDbContext dbContext,
    ICatalogExamSnapshotProvider catalog,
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
        return ToView(attempt, snapshot);
    }

    public async Task<AnswerBatchResult?> SaveAnswersAsync(
        Guid attemptId,
        SaveAnswersCommand command,
        CancellationToken cancellationToken)
    {
        var attempt = await dbContext.Attempts.SingleOrDefaultAsync(item => item.Id == attemptId, cancellationToken);
        if (attempt is null)
        {
            return null;
        }

        var accepted = attempt.AcceptAnswers(command.Sequence, command.Answers, timeProvider.GetUtcNow());
        if (!accepted)
        {
            await dbContext.SaveChangesAsync(cancellationToken);
            return new AnswerBatchResult(false, attempt.Status.ToString(), attempt.LastAcceptedSequence);
        }

        await dbContext.SaveChangesAsync(cancellationToken);
        return new AnswerBatchResult(true, attempt.Status.ToString(), attempt.LastAcceptedSequence);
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
            JsonSerializer.Deserialize<Dictionary<string, string>>(attempt.AnswersJson) ?? new Dictionary<string, string>(),
            attempt.LastAcceptedSequence);
    }
}

public sealed record CreateAttemptCommand(Guid ExamId, Guid ExamVersionId, string? CandidateName, string? SectionType);

public sealed record SaveAnswersCommand(long Sequence, IReadOnlyDictionary<string, string> Answers);

public sealed record AnswerBatchResult(bool Accepted, string Status, long AcceptedSequence);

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
    IReadOnlyDictionary<string, string> Answers,
    long LastAcceptedSequence);
