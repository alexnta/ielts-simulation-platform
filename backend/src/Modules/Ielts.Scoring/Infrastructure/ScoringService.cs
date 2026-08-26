using System.Text.Json;
using Ielts.BuildingBlocks.Contracts;
using Ielts.Scoring.Domain;
using Microsoft.EntityFrameworkCore;

namespace Ielts.Scoring.Infrastructure;

public sealed class ScoringService(
    ScoringDbContext dbContext,
    ICatalogAnswerKeyProvider catalogAnswerKeys,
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
        return IntegrationEventConsumptionResult.Handled;
    }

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
