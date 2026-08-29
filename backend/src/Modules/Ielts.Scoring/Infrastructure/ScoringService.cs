using System.Text.Json;
using Ielts.BuildingBlocks.Contracts;
using Ielts.BuildingBlocks.Outbox;
using Ielts.Scoring.Domain;
using Microsoft.EntityFrameworkCore;

namespace Ielts.Scoring.Infrastructure;

public sealed class ScoringService(
    ScoringDbContext dbContext,
    ICatalogAnswerKeyProvider catalogAnswerKeys,
    OutboxSignal outboxSignal,
    TimeProvider timeProvider)
{
    public async Task<IntegrationEventConsumptionResult> ConsumeAttemptSubmittedAsync(
        IntegrationEventEnvelope envelope,
        CancellationToken cancellationToken)
    {
        ArgumentNullException.ThrowIfNull(envelope);

        var submittedEvent = JsonSerializer.Deserialize<AttemptSubmittedEventV1>(envelope.PayloadJson);
        var submission = submittedEvent is null
            ? null
            : JsonSerializer.Deserialize<AttemptSubmissionSnapshotV1>(submittedEvent.SubmissionJson);
        if (submission is null || submission.SchemaVersion != ScoringContractVersions.SubmissionSnapshotV1)
        {
            throw new InvalidOperationException(
                $"Attempt submitted event {envelope.EventId} does not contain a supported submission snapshot.");
        }

        var alreadyConsumed = await dbContext.InboxMessages.AnyAsync(
            message => message.EventId == envelope.EventId,
            cancellationToken);
        if (alreadyConsumed)
        {
            return IntegrationEventConsumptionResult.Handled;
        }

        var answerKeys = await catalogAnswerKeys.GetPublishedAnswerKeysAsync(submission.ExamVersionId, cancellationToken);
        if (answerKeys is null)
        {
            return IntegrationEventConsumptionResult.Retry;
        }

        var gradedAtUtc = timeProvider.GetUtcNow();
        var gradedResult = ObjectiveGrader.Grade(submission, answerKeys, BandConversionTable.V1, gradedAtUtc);
        await UpsertGradedAttemptAsync(gradedResult, cancellationToken);
        await EnqueueWritingForMarkingAsync(submission, answerKeys, cancellationToken);

        var gradedEventId = Guid.NewGuid();
        var gradedEvent = new AttemptGradedEventV1(
            gradedEventId,
            "AttemptGraded",
            ScoringContractVersions.GradedAttemptV1,
            gradedAtUtc,
            Guid.TryParse(envelope.CorrelationId, out var correlationId) ? correlationId : gradedEventId,
            envelope.EventId,
            submission.AttemptId,
            JsonSerializer.Serialize(gradedResult));
        dbContext.OutboxMessages.Add(new ScoringOutboxMessage(
            gradedEventId,
            gradedEvent.EventType,
            gradedEvent.SchemaVersion,
            gradedEvent.AggregateId,
            gradedEvent.OccurredAtUtc,
            JsonSerializer.Serialize(gradedEvent),
            correlationId: envelope.CorrelationId,
            causationId: envelope.EventId.ToString()));
        dbContext.InboxMessages.Add(new ScoringInboxMessage(
            envelope.EventId,
            envelope.EventType,
            envelope.AggregateId,
            gradedAtUtc));
        await dbContext.SaveChangesAsync(cancellationToken);
        // Hand AttemptGraded to Report immediately instead of waiting for its idle poll.
        outboxSignal.Notify(ScoringOutboxStore.StoreKey);
        return IntegrationEventConsumptionResult.Handled;
    }

    /// <summary>
    /// Every Essay answer becomes a marking task. Redelivery is safe: an attempt/question pair
    /// already queued is left alone, so a re-consumed event never duplicates or resets a mark.
    /// </summary>
    private async Task EnqueueWritingForMarkingAsync(
        AttemptSubmissionSnapshotV1 submission,
        IReadOnlyList<CatalogQuestionAnswerKeyV1> answerKeys,
        CancellationToken cancellationToken)
    {
        var essays = answerKeys
            .Where(key => string.Equals(key.Type, "Essay", StringComparison.OrdinalIgnoreCase) &&
                          string.Equals(key.SectionType, submission.SectionType, StringComparison.OrdinalIgnoreCase))
            .ToList();
        if (essays.Count == 0)
        {
            return;
        }

        var existing = await dbContext.WritingSubmissions
            .Where(item => item.AttemptId == submission.AttemptId)
            .Select(item => item.QuestionId)
            .ToListAsync(cancellationToken);

        foreach (var essay in essays)
        {
            if (existing.Contains(essay.QuestionId))
            {
                continue;
            }

            submission.Answers.TryGetValue(essay.QuestionId.ToString(), out var answer);
            var text = answer.ValueKind == JsonValueKind.String ? answer.GetString() ?? string.Empty : string.Empty;
            dbContext.WritingSubmissions.Add(new WritingSubmission(
                Guid.NewGuid(),
                submission.AttemptId,
                submission.ExamId,
                submission.ExamVersionId,
                essay.QuestionId,
                essay.Number,
                text,
                CountWords(text),
                submission.SubmittedAtUtc));
        }
    }

    internal static int CountWords(string text) =>
        text.Split((char[]?)null, StringSplitOptions.RemoveEmptyEntries).Length;

    private async Task UpsertGradedAttemptAsync(GradedAttemptResultV1 gradedResult, CancellationToken cancellationToken)
    {
        var existing = await dbContext.GradedAttempts.SingleOrDefaultAsync(
            graded => graded.Id == gradedResult.AttemptId,
            cancellationToken);
        if (existing is null)
        {
            dbContext.GradedAttempts.Add(new GradedAttempt(
                gradedResult.AttemptId,
                gradedResult.ExamId,
                gradedResult.ExamVersionId,
                gradedResult.SectionType,
                gradedResult.ContentHash,
                gradedResult.CorrectCount,
                gradedResult.ObjectiveQuestionCount,
                gradedResult.AnsweredCount,
                gradedResult.Band,
                gradedResult.BandConversionVersion,
                gradedResult.IsBandProvisional,
                gradedResult.GradedAtUtc,
                JsonSerializer.Serialize(gradedResult)));
            return;
        }

        if (gradedResult.GradedAtUtc >= existing.GradedAtUtc)
        {
            existing.Update(
                gradedResult.CorrectCount,
                gradedResult.ObjectiveQuestionCount,
                gradedResult.AnsweredCount,
                gradedResult.Band,
                gradedResult.BandConversionVersion,
                gradedResult.IsBandProvisional,
                gradedResult.GradedAtUtc,
                JsonSerializer.Serialize(gradedResult));
        }
    }
}
