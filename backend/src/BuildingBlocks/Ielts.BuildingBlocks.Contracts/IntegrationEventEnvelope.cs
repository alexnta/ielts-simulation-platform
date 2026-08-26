namespace Ielts.BuildingBlocks.Contracts;

public sealed record IntegrationEventEnvelope(
    Guid EventId,
    string EventType,
    int SchemaVersion,
    DateTimeOffset OccurredAtUtc,
    string CorrelationId,
    string? CausationId,
    Guid AggregateId,
    string PayloadJson);

public enum IntegrationEventConsumptionResult
{
    Handled,
    Retry
}

public interface IIntegrationEventConsumer
{
    string EventType { get; }

    Task<IntegrationEventConsumptionResult> ConsumeAsync(
        IntegrationEventEnvelope envelope,
        CancellationToken cancellationToken);
}
