namespace Ielts.BuildingBlocks.Contracts;

public abstract record IntegrationEvent(
    Guid EventId,
    DateTimeOffset OccurredAt,
    string CorrelationId,
    string? CausationId,
    int SchemaVersion);
