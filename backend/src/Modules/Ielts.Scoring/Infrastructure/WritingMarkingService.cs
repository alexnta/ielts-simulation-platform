using System.Text.Json;
using Ielts.BuildingBlocks.Contracts;
using Ielts.BuildingBlocks.Outbox;
using Ielts.Scoring.Domain;
using Microsoft.EntityFrameworkCore;

namespace Ielts.Scoring.Infrastructure;

public sealed record WritingQueueItem(
    Guid Id,
    Guid AttemptId,
    Guid ExamId,
    Guid ExamVersionId,
    Guid QuestionId,
    int TaskNumber,
    int WordCount,
    DateTimeOffset SubmittedAtUtc,
    string Status,
    decimal? OverallBand,
    DateTimeOffset? MarkedAtUtc,
    string? MarkedBy);

public sealed record WritingSubmissionDetails(
    Guid Id,
    Guid AttemptId,
    Guid ExamId,
    Guid ExamVersionId,
    Guid QuestionId,
    int TaskNumber,
    string EssayText,
    int WordCount,
    DateTimeOffset SubmittedAtUtc,
    string Status,
    string? Mode,
    decimal? TaskAchievement,
    decimal? CoherenceCohesion,
    decimal? LexicalResource,
    decimal? GrammaticalRange,
    decimal? OverallBand,
    string? Feedback,
    string? MarkedBy,
    DateTimeOffset? MarkedAtUtc);

/// <summary>Either four criteria bands, or one overall band. The caller picks the mode.</summary>
public sealed record WritingMarkCommand(
    string Mode,
    decimal? TaskAchievement,
    decimal? CoherenceCohesion,
    decimal? LexicalResource,
    decimal? GrammaticalRange,
    decimal? OverallBand,
    string? Feedback);

public sealed record WritingMarkResult(string Outcome, WritingSubmissionDetails? Submission, IReadOnlyList<string> Errors);

public sealed class WritingMarkingService(ScoringDbContext dbContext, OutboxSignal outboxSignal, TimeProvider timeProvider)
{
    public async Task<IReadOnlyList<WritingQueueItem>> GetQueueAsync(string? status, CancellationToken cancellationToken)
    {
        var query = dbContext.WritingSubmissions.AsNoTracking();
        if (Enum.TryParse<WritingMarkingStatus>(status, ignoreCase: true, out var parsed))
        {
            query = query.Where(item => item.Status == parsed);
        }

        return await query
            .OrderBy(item => item.Status)
            .ThenBy(item => item.SubmittedAtUtc)
            .Select(item => new WritingQueueItem(
                item.Id,
                item.AttemptId,
                item.ExamId,
                item.ExamVersionId,
                item.QuestionId,
                item.TaskNumber,
                item.WordCount,
                item.SubmittedAtUtc,
                item.Status.ToString(),
                item.OverallBand,
                item.MarkedAtUtc,
                item.MarkedBy))
            .ToListAsync(cancellationToken);
    }

    public async Task<WritingSubmissionDetails?> GetAsync(Guid id, CancellationToken cancellationToken)
    {
        var submission = await dbContext.WritingSubmissions.AsNoTracking()
            .SingleOrDefaultAsync(item => item.Id == id, cancellationToken);
        return submission is null ? null : Project(submission);
    }

    public async Task<WritingMarkResult> MarkAsync(
        Guid id,
        WritingMarkCommand command,
        string markedBy,
        CancellationToken cancellationToken)
    {
        ArgumentNullException.ThrowIfNull(command);

        var submission = await dbContext.WritingSubmissions.SingleOrDefaultAsync(item => item.Id == id, cancellationToken);
        if (submission is null)
        {
            return new WritingMarkResult("NotFound", null, ["Writing submission not found."]);
        }

        var now = timeProvider.GetUtcNow();
        try
        {
            if (string.Equals(command.Mode, "Criteria", StringComparison.OrdinalIgnoreCase))
            {
                if (command.TaskAchievement is not { } task ||
                    command.CoherenceCohesion is not { } coherence ||
                    command.LexicalResource is not { } lexical ||
                    command.GrammaticalRange is not { } grammar)
                {
                    return new WritingMarkResult("Rejected", null, ["Criteria marking requires all four bands."]);
                }

                submission.MarkByCriteria(task, coherence, lexical, grammar, command.Feedback, markedBy, now);
            }
            else if (string.Equals(command.Mode, "Overall", StringComparison.OrdinalIgnoreCase))
            {
                if (command.OverallBand is not { } overall)
                {
                    return new WritingMarkResult("Rejected", null, ["Overall marking requires an overall band."]);
                }

                submission.MarkOverall(overall, command.Feedback, markedBy, now);
            }
            else
            {
                return new WritingMarkResult("Rejected", null, ["Mode must be 'Criteria' or 'Overall'."]);
            }
        }
        catch (ArgumentOutOfRangeException exception)
        {
            return new WritingMarkResult("Rejected", null, [exception.Message]);
        }

        await PublishWhenAttemptCompleteAsync(submission.AttemptId, now, cancellationToken);
        await dbContext.SaveChangesAsync(cancellationToken);
        outboxSignal.Notify(ScoringOutboxStore.StoreKey);
        return new WritingMarkResult("Marked", Project(submission), []);
    }

    /// <summary>
    /// The candidate only sees a Writing band once every task of the attempt has been marked,
    /// so the event is published on the mark that completes the attempt.
    /// </summary>
    private async Task PublishWhenAttemptCompleteAsync(Guid attemptId, DateTimeOffset now, CancellationToken cancellationToken)
    {
        var tasks = await dbContext.WritingSubmissions
            .Where(item => item.AttemptId == attemptId)
            .ToListAsync(cancellationToken);
        if (tasks.Count == 0 || tasks.Exists(item => item.Status != WritingMarkingStatus.Marked))
        {
            return;
        }

        var alreadyPublished = await dbContext.OutboxMessages
            .AnyAsync(message => message.AggregateId == attemptId && message.EventType == "WritingMarked", cancellationToken);
        if (alreadyPublished)
        {
            return;
        }

        var marks = tasks
            .OrderBy(item => item.TaskNumber)
            .Select(item => new WritingTaskMarkV1(
                item.QuestionId,
                item.TaskNumber,
                item.WordCount,
                item.Mode?.ToString() ?? "Overall",
                item.TaskAchievement,
                item.CoherenceCohesion,
                item.LexicalResource,
                item.GrammaticalRange,
                item.OverallBand ?? 0m,
                item.Feedback,
                item.MarkedAtUtc ?? now))
            .ToList();

        // IELTS weights Task 2 double when combining the two Writing tasks.
        var weighted = marks.Sum(mark => mark.OverallBand * (mark.TaskNumber >= 2 ? 2m : 1m));
        var weight = marks.Sum(mark => mark.TaskNumber >= 2 ? 2m : 1m);
        var overall = WritingSubmission.RoundToHalfBand(weight == 0m ? 0m : weighted / weight);

        var eventId = Guid.NewGuid();
        var payload = new WritingMarkedEventV1(
            eventId,
            "WritingMarked",
            ScoringContractVersions.WritingMarkedV1,
            now,
            eventId,
            eventId,
            attemptId,
            attemptId,
            overall,
            marks);
        dbContext.OutboxMessages.Add(new ScoringOutboxMessage(
            eventId,
            payload.EventType,
            payload.SchemaVersion,
            attemptId,
            now,
            JsonSerializer.Serialize(payload)));
    }

    private static WritingSubmissionDetails Project(WritingSubmission item) => new(
        item.Id,
        item.AttemptId,
        item.ExamId,
        item.ExamVersionId,
        item.QuestionId,
        item.TaskNumber,
        item.EssayText,
        item.WordCount,
        item.SubmittedAtUtc,
        item.Status.ToString(),
        item.Mode?.ToString(),
        item.TaskAchievement,
        item.CoherenceCohesion,
        item.LexicalResource,
        item.GrammaticalRange,
        item.OverallBand,
        item.Feedback,
        item.MarkedBy,
        item.MarkedAtUtc);
}
