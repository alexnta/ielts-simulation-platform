using System.Text.Json;

namespace Ielts.BuildingBlocks.Contracts;

public static class ScoringContractVersions
{
    public const int SubmissionSnapshotV1 = 1;
    public const int GradedAttemptV1 = 1;
    public const int BandConversionV1 = 1;
}

public sealed record AttemptSubmissionSnapshotV1(
    int SchemaVersion,
    Guid AttemptId,
    Guid ExamId,
    Guid ExamVersionId,
    string ContentHash,
    string SectionType,
    DateTimeOffset SubmittedAtUtc,
    IReadOnlyDictionary<string, JsonElement> Answers,
    IReadOnlyDictionary<string, bool> ReviewFlags,
    long LastAcceptedSequence);

public sealed record AttemptGradedEventV1(
    Guid EventId,
    string EventType,
    int SchemaVersion,
    DateTimeOffset OccurredAtUtc,
    Guid CorrelationId,
    Guid CausationId,
    Guid AggregateId,
    string GradedResultJson);

public sealed record GradedQuestionOutcomeV1(
    Guid QuestionId,
    int Number,
    string Type,
    bool Answered,
    bool? IsCorrect,
    string Outcome);

public sealed record GradedAttemptResultV1(
    int SchemaVersion,
    Guid AttemptId,
    Guid ExamId,
    Guid ExamVersionId,
    string SectionType,
    string ContentHash,
    int CorrectCount,
    int ObjectiveQuestionCount,
    int AnsweredCount,
    decimal? Band,
    int BandConversionVersion,
    bool IsBandProvisional,
    DateTimeOffset GradedAtUtc,
    IReadOnlyList<GradedQuestionOutcomeV1> Questions);
