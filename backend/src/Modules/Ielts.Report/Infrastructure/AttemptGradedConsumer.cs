using System.Text.Json;
using Ielts.BuildingBlocks.Contracts;
using Ielts.Report.Domain;
using Microsoft.EntityFrameworkCore;

namespace Ielts.Report.Infrastructure;

public sealed class AttemptGradedConsumer(ReportDbContext dbContext) : IIntegrationEventConsumer
{
    public string EventType => "AttemptGraded";

    public async Task<IntegrationEventConsumptionResult> ConsumeAsync(
        IntegrationEventEnvelope envelope,
        CancellationToken cancellationToken)
    {
        ArgumentNullException.ThrowIfNull(envelope);
        var gradedEvent = JsonSerializer.Deserialize<AttemptGradedEventV1>(envelope.PayloadJson)
            ?? throw new InvalidOperationException($"Attempt graded event {envelope.EventId} payload is invalid.");
        var gradedResult = JsonSerializer.Deserialize<GradedAttemptResultV1>(gradedEvent.GradedResultJson);
        if (gradedResult is null || gradedResult.SchemaVersion != ScoringContractVersions.GradedAttemptV1)
        {
            throw new InvalidOperationException(
                $"Attempt graded event {envelope.EventId} does not contain a supported graded result.");
        }

        var existing = await dbContext.AttemptReports.SingleOrDefaultAsync(
            report => report.Id == gradedResult.AttemptId,
            cancellationToken);
        if (existing is null)
        {
            dbContext.AttemptReports.Add(new AttemptReport(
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
                gradedEvent.GradedResultJson));
        }
        else if (gradedResult.GradedAtUtc >= existing.GradedAtUtc)
        {
            existing.Update(
                gradedResult.CorrectCount,
                gradedResult.ObjectiveQuestionCount,
                gradedResult.AnsweredCount,
                gradedResult.Band,
                gradedResult.BandConversionVersion,
                gradedResult.IsBandProvisional,
                gradedResult.GradedAtUtc,
                gradedEvent.GradedResultJson);
        }

        await dbContext.SaveChangesAsync(cancellationToken);
        return IntegrationEventConsumptionResult.Handled;
    }
}
