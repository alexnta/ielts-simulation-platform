using System.Text.Json;

namespace Ielts.BuildingBlocks.Contracts;

public static class ScoringContractVersions
{
    public const int SubmissionSnapshotV1 = 1;
    public const int GradedAttemptV1 = 1;
    public const int BandConversionV1 = 1;
    public const int WritingMarkedV1 = 1;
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

public sealed record WritingTaskMarkV1(
    Guid QuestionId,
    int TaskNumber,
    int WordCount,
    string Mode,
    decimal? TaskAchievement,
    decimal? CoherenceCohesion,
    decimal? LexicalResource,
    decimal? GrammaticalRange,
    decimal OverallBand,
    string? Feedback,
    DateTimeOffset MarkedAtUtc);

/// <summary>
/// Published when every Writing task of an attempt has been marked by a person. Writing is
/// never scored automatically, so this is the only source of a Writing band.
/// </summary>
public sealed record WritingMarkedEventV1(
    Guid EventId,
    string EventType,
    int SchemaVersion,
    DateTimeOffset OccurredAtUtc,
    Guid CorrelationId,
    Guid CausationId,
    Guid AggregateId,
    Guid AttemptId,
    decimal OverallBand,
    IReadOnlyList<WritingTaskMarkV1> Tasks);
