namespace Ielts.BuildingBlocks.Contracts;

public static class CatalogContractVersions
{
    public const int ExamSnapshotV1 = 1;
}

public interface ICatalogExamSnapshotProvider
{
    Task<PublishedExamSnapshot?> GetPublishedExamSnapshotAsync(
        Guid examId,
        Guid examVersionId,
        CancellationToken cancellationToken);
}

public sealed record PublishedExamSnapshot(
    int SchemaVersion,
    Guid ExamId,
    string ExamCode,
    string ExamName,
    Guid ExamVersionId,
    int VersionNumber,
    string ContentHash,
    IReadOnlyList<ExamSectionSnapshot> Sections);

public sealed record ExamSectionSnapshot(
    Guid Id,
    string Type,
    int DurationSeconds,
    int DisplayOrder,
    IReadOnlyList<ExamPartSnapshot> Parts);

public sealed record ExamPartSnapshot(
    Guid Id,
    int Number,
    string Title,
    int DisplayOrder,
    IReadOnlyList<ExamQuestionGroupSnapshot> QuestionGroups);

public sealed record ExamQuestionGroupSnapshot(
    Guid Id,
    string Title,
    string Instructions,
    string ContentJson,
    IReadOnlyList<ExamQuestionSnapshot> Questions);

public sealed record ExamQuestionSnapshot(
    Guid Id,
    int Number,
    string Type,
    string DefinitionJson,
    int DisplayOrder);

public sealed record AttemptSubmittedEventV1(
    Guid EventId,
    string EventType,
    int SchemaVersion,
    DateTimeOffset OccurredAtUtc,
    Guid CorrelationId,
    Guid CausationId,
    Guid AggregateId,
    string SubmissionJson);
