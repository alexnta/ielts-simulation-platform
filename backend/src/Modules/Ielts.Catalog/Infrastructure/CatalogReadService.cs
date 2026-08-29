using Ielts.Catalog.Domain;
using Ielts.BuildingBlocks.Contracts;
using Microsoft.EntityFrameworkCore;

namespace Ielts.Catalog.Infrastructure;

public sealed class CatalogReadService(CatalogDbContext dbContext) : ICatalogExamSnapshotProvider
{
    public async Task<PublishedExamSnapshot?> GetPublishedExamSnapshotAsync(
        Guid examId,
        Guid examVersionId,
        CancellationToken cancellationToken)
    {
        return await dbContext.ExamVersions
            .AsNoTracking()
            .Where(version =>
                version.Id == examVersionId &&
                version.ExamId == examId &&
                version.Status == ExamVersionStatus.Published)
            .Select(version => new PublishedExamSnapshot(
                CatalogContractVersions.ExamSnapshotV1,
                version.Exam.Id,
                version.Exam.Code,
                version.Exam.Name,
                version.Id,
                version.VersionNumber,
                version.ContentHash,
                version.Sections
                    .OrderBy(section => section.DisplayOrder)
                    .Select(section => new ExamSectionSnapshot(
                        section.Id,
                        section.Type.ToString(),
                        section.DurationSeconds,
                        section.DisplayOrder,
                        section.Parts
                            .OrderBy(part => part.DisplayOrder)
                            .Select(part => new ExamPartSnapshot(
                                part.Id,
                                part.Number,
                                part.Title,
                                part.DisplayOrder,
                                part.QuestionGroups
                                    .OrderBy(group => group.Questions.Min(question => question.DisplayOrder))
                                    .Select(group => new ExamQuestionGroupSnapshot(
                                        group.Id,
                                        group.Title,
                                        group.Instructions,
                                        group.ContentJson,
                                        group.Questions
                                            .OrderBy(question => question.DisplayOrder)
                                            .Select(question => new ExamQuestionSnapshot(
                                                question.Id,
                                                question.Number,
                                                question.Type.ToString(),
                                                question.DefinitionJson,
                                                question.DisplayOrder))
                                            .ToList()))
                                    .ToList()))
                            .ToList()))
                    .ToList()))
            .SingleOrDefaultAsync(cancellationToken);
    }

    public async Task<IReadOnlyList<ExamSummary>> GetPublishedExamsAsync(CancellationToken cancellationToken)
    {
        var publishedVersions = await dbContext.ExamVersions
            .AsNoTracking()
            .Where(version => version.Status == ExamVersionStatus.Published)
            .OrderBy(version => version.Exam.Code)
            .ThenByDescending(version => version.VersionNumber)
            .Select(version => new ExamSummary(
                version.Exam.Id,
                version.Exam.Code,
                version.Exam.Name,
                version.Id,
                version.VersionNumber,
                version.PublishedAt,
                version.Sections
                    .OrderBy(section => section.DisplayOrder)
                    .Select(section => new ExamSectionSummary(
                        section.Type.ToString(),
                        section.DurationSeconds,
                        section.Parts.Count,
                        section.Parts.SelectMany(part => part.QuestionGroups).SelectMany(group => group.Questions).Count()))
                    .ToList()))
            .ToListAsync(cancellationToken);

        return SelectLatestPublishedVersions(publishedVersions);
    }

    public static IReadOnlyList<ExamSummary> SelectLatestPublishedVersions(IEnumerable<ExamSummary> publishedVersions)
    {
        return publishedVersions
            .GroupBy(version => version.ExamId)
            .Select(versions => versions.MaxBy(version => version.VersionNumber)!)
            .OrderBy(version => version.Code, StringComparer.Ordinal)
            .ToList();
    }

    public async Task<ExamVersionDetails?> GetPublishedVersionAsync(
        Guid examId,
        Guid versionId,
        CancellationToken cancellationToken)
    {
        return await dbContext.ExamVersions
            .AsNoTracking()
            .Where(version => version.Id == versionId && version.ExamId == examId && version.Status == ExamVersionStatus.Published)
            .Select(version => new ExamVersionDetails(
                version.Exam.Id,
                version.Exam.Code,
                version.Exam.Name,
                version.Id,
                version.VersionNumber,
                version.ContentHash,
                version.Sections
                    .OrderBy(section => section.DisplayOrder)
                    .Select(section => new SectionDetails(
                        section.Id,
                        section.Type.ToString(),
                        section.DurationSeconds,
                        section.Parts
                            .OrderBy(part => part.DisplayOrder)
                            .Select(part => new PartDetails(
                                part.Id,
                                part.Number,
                                part.Title,
                                part.QuestionGroups
                                    .OrderBy(group => group.Questions.Min(question => question.DisplayOrder))
                                    .Select(group => new QuestionGroupDetails(
                                        group.Id,
                                        group.Title,
                                        group.Instructions,
                                        group.ContentJson,
                                        group.Questions
                                            .OrderBy(question => question.DisplayOrder)
                                            .Select(question => new QuestionDetails(
                                                question.Id,
                                                question.Number,
                                                question.Type.ToString(),
                                                question.DefinitionJson,
                                                question.DisplayOrder))
                                            .ToList()))
                                    .ToList()))
                            .ToList()))
                    .ToList()))
            .SingleOrDefaultAsync(cancellationToken);
    }
}

public sealed record ExamSummary(
    Guid ExamId,
    string Code,
    string Name,
    Guid ExamVersionId,
    int VersionNumber,
    DateTimeOffset? PublishedAt,
    IReadOnlyList<ExamSectionSummary> Sections);

public sealed record ExamSectionSummary(
    string Type,
    int DurationSeconds,
    int PartCount,
    int QuestionCount);

public sealed record ExamVersionDetails(
    Guid ExamId,
    string Code,
    string Name,
    Guid ExamVersionId,
    int VersionNumber,
    string ContentHash,
    IReadOnlyList<SectionDetails> Sections);

public sealed record SectionDetails(
    Guid Id,
    string Type,
    int DurationSeconds,
    IReadOnlyList<PartDetails> Parts);

public sealed record PartDetails(
    Guid Id,
    int Number,
    string Title,
    IReadOnlyList<QuestionGroupDetails> QuestionGroups);

public sealed record QuestionGroupDetails(
    Guid Id,
    string Title,
    string Instructions,
    string ContentJson,
    IReadOnlyList<QuestionDetails> Questions);

public sealed record QuestionDetails(
    Guid Id,
    int Number,
    string Type,
    string DefinitionJson,
    int DisplayOrder);
