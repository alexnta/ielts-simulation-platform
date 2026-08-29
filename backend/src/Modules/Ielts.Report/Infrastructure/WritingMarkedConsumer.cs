using System.Text.Json;
using Ielts.BuildingBlocks.Contracts;
using Microsoft.EntityFrameworkCore;

namespace Ielts.Report.Infrastructure;

/// <summary>
/// Applies a human Writing mark to the attempt read model. The objective report is created by
/// AttemptGraded on submit, so a mark arriving first is retried rather than dropped.
/// </summary>
public sealed class WritingMarkedConsumer(ReportDbContext dbContext) : IIntegrationEventConsumer
{
    // The stored document is handed to the API response verbatim, so it must use the same
    // camelCase naming the rest of the report uses.
    private static readonly JsonSerializerOptions StorageOptions = new()
    {
        PropertyNamingPolicy = JsonNamingPolicy.CamelCase
    };

    public string EventType => "WritingMarked";

    public async Task<IntegrationEventConsumptionResult> ConsumeAsync(
        IntegrationEventEnvelope envelope,
        CancellationToken cancellationToken)
    {
        ArgumentNullException.ThrowIfNull(envelope);
        var marked = JsonSerializer.Deserialize<WritingMarkedEventV1>(envelope.PayloadJson)
            ?? throw new InvalidOperationException($"Writing marked event {envelope.EventId} payload is invalid.");
        if (marked.SchemaVersion != ScoringContractVersions.WritingMarkedV1)
        {
            throw new InvalidOperationException(
                $"Writing marked event {envelope.EventId} uses unsupported schema version {marked.SchemaVersion}.");
        }

        var report = await dbContext.AttemptReports.SingleOrDefaultAsync(
            item => item.Id == marked.AttemptId,
            cancellationToken);
        if (report is null)
        {
            return IntegrationEventConsumptionResult.Retry;
        }

        report.SetWritingMark(JsonSerializer.Serialize(new
        {
            schemaVersion = marked.SchemaVersion,
            overallBand = marked.OverallBand,
            markedAtUtc = marked.OccurredAtUtc,
            tasks = marked.Tasks
        }, StorageOptions));
        await dbContext.SaveChangesAsync(cancellationToken);
        return IntegrationEventConsumptionResult.Handled;
    }
}
