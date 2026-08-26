namespace Ielts.Scoring.Domain;

public sealed class GradedAttempt
{
    private GradedAttempt()
    {
    }

    public GradedAttempt(
        Guid attemptId,
        Guid examId,
        Guid examVersionId,
        string sectionType,
        string contentHash,
        int correctCount,
        int objectiveQuestionCount,
        int answeredCount,
        decimal? band,
        int bandConversionVersion,
        bool isBandProvisional,
        DateTimeOffset gradedAtUtc,
        string resultJson)
    {
        Id = attemptId;
        ExamId = examId;
        ExamVersionId = examVersionId;
        SectionType = sectionType;
        ContentHash = contentHash;
        CorrectCount = correctCount;
        ObjectiveQuestionCount = objectiveQuestionCount;
        AnsweredCount = answeredCount;
        Band = band;
        BandConversionVersion = bandConversionVersion;
        IsBandProvisional = isBandProvisional;
        GradedAtUtc = gradedAtUtc;
        ResultJson = resultJson;
    }

    public Guid Id { get; private set; }

    public Guid ExamId { get; private set; }

    public Guid ExamVersionId { get; private set; }

    public string SectionType { get; private set; } = string.Empty;

    public string ContentHash { get; private set; } = string.Empty;

    public int CorrectCount { get; private set; }

    public int ObjectiveQuestionCount { get; private set; }

    public int AnsweredCount { get; private set; }

    public decimal? Band { get; private set; }

    public int BandConversionVersion { get; private set; }

    public bool IsBandProvisional { get; private set; }

    public DateTimeOffset GradedAtUtc { get; private set; }

    public string ResultJson { get; private set; } = "{}";

    public void Update(
        int correctCount,
        int objectiveQuestionCount,
        int answeredCount,
        decimal? band,
        int bandConversionVersion,
        bool isBandProvisional,
        DateTimeOffset gradedAtUtc,
        string resultJson)
    {
        CorrectCount = correctCount;
        ObjectiveQuestionCount = objectiveQuestionCount;
        AnsweredCount = answeredCount;
        Band = band;
        BandConversionVersion = bandConversionVersion;
        IsBandProvisional = isBandProvisional;
        GradedAtUtc = gradedAtUtc;
        ResultJson = resultJson;
    }
}

public sealed class ScoringInboxMessage
{
    private ScoringInboxMessage()
    {
    }

    public ScoringInboxMessage(Guid eventId, string eventType, Guid aggregateId, DateTimeOffset consumedAtUtc)
    {
        EventId = eventId;
        EventType = eventType;
        AggregateId = aggregateId;
        ConsumedAtUtc = consumedAtUtc;
    }

    public Guid EventId { get; private set; }

    public string EventType { get; private set; } = string.Empty;

    public Guid AggregateId { get; private set; }

    public DateTimeOffset ConsumedAtUtc { get; private set; }
}

public sealed class ScoringOutboxMessage
{
    private ScoringOutboxMessage()
    {
    }

    public ScoringOutboxMessage(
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
