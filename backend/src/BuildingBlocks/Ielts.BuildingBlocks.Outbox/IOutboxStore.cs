namespace Ielts.BuildingBlocks.Outbox;

public sealed record PendingOutboxMessage(
    Guid EventId,
    string EventType,
    int SchemaVersion,
    Guid AggregateId,
    DateTimeOffset OccurredAtUtc,
    string? CorrelationId,
    string? CausationId,
    int Attempts,
    string PayloadJson);

/// <summary>
/// Module-owned transactional outbox store. Each module implements this against its own
/// DbContext so persistence boundaries stay inside the module.
/// </summary>
public interface IOutboxStore
{
    Task<IReadOnlyList<PendingOutboxMessage>> GetPendingAsync(int batchSize, CancellationToken cancellationToken);

    Task MarkProcessedAsync(Guid eventId, CancellationToken cancellationToken);

    Task MarkFailedAsync(Guid eventId, string errorMessage, TimeSpan retryDelay, bool deadLetter, CancellationToken cancellationToken);
}
