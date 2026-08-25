namespace Ielts.Attempt.Domain;

public sealed class AttemptOutboxMessage
{
    private AttemptOutboxMessage()
    {
    }

    public AttemptOutboxMessage(
        Guid id,
        string eventType,
        int schemaVersion,
        Guid aggregateId,
        DateTimeOffset occurredAtUtc,
        string payloadJson)
    {
        Id = id;
        EventType = eventType;
        SchemaVersion = schemaVersion;
        AggregateId = aggregateId;
        OccurredAtUtc = occurredAtUtc;
        PayloadJson = payloadJson;
    }

    public Guid Id { get; private set; }

    public string EventType { get; private set; } = string.Empty;

    public int SchemaVersion { get; private set; }

    public Guid AggregateId { get; private set; }

    public DateTimeOffset OccurredAtUtc { get; private set; }

    public string PayloadJson { get; private set; } = "{}";

    public DateTimeOffset? ProcessedAtUtc { get; private set; }
}
