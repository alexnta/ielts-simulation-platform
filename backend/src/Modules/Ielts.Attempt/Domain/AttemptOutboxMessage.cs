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
        string payloadJson,
        string? correlationId = null,
        string? causationId = null)
    {
        Id = id;
        EventType = eventType;
        SchemaVersion = schemaVersion;
        AggregateId = aggregateId;
        OccurredAtUtc = occurredAtUtc;
        PayloadJson = payloadJson;
        CorrelationId = correlationId;
        CausationId = causationId;
    }

    public Guid Id { get; private set; }

    public string EventType { get; private set; } = string.Empty;

    public int SchemaVersion { get; private set; }

    public Guid AggregateId { get; private set; }

    public DateTimeOffset OccurredAtUtc { get; private set; }

    public string PayloadJson { get; private set; } = "{}";

    public string? CorrelationId { get; private set; }

    public string? CausationId { get; private set; }

    public int Attempts { get; private set; }

    public DateTimeOffset? NextAttemptAtUtc { get; private set; }

    public string? LastError { get; private set; }

    public DateTimeOffset? ProcessedAtUtc { get; private set; }

    public void MarkProcessed(DateTimeOffset now)
    {
        ProcessedAtUtc = now;
        LastError = null;
    }

    public void MarkFailed(DateTimeOffset now, string error, TimeSpan retryDelay, bool deadLetter)
    {
        Attempts++;
        LastError = error;
        if (deadLetter)
        {
            ProcessedAtUtc = now;
            NextAttemptAtUtc = null;
            return;
        }

        NextAttemptAtUtc = now + retryDelay;
    }
}
