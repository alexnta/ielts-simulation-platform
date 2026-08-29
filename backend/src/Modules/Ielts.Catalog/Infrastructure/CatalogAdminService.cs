using System.Text.Json;
using Ielts.Catalog.Domain;
using Microsoft.EntityFrameworkCore;

namespace Ielts.Catalog.Infrastructure;

public sealed record AdminExamSummary(
    Guid ExamId,
    string Code,
    string Name,
    Guid ExamVersionId,
    int VersionNumber,
    string Status,
    string ContentHash,
    DateTimeOffset? PublishedAt,
    int QuestionCount,
    int MissingAnswerKeyCount);

public sealed record AdminVersionDetails(
    Guid ExamId,
    string Code,
    string Name,
    Guid ExamVersionId,
    int VersionNumber,
    string Status,
    IReadOnlyList<AdminSectionDetails> Sections);

public sealed record AdminSectionDetails(
    Guid Id,
    string Type,
    int DurationSeconds,
    IReadOnlyList<AdminPartDetails> Parts);

public sealed record AdminPartDetails(
    Guid Id,
    int Number,
    string Title,
    IReadOnlyList<AdminGroupDetails> QuestionGroups);

public sealed record AdminGroupDetails(
    Guid Id,
    string Title,
    string Instructions,
    string ContentJson,
    IReadOnlyList<AdminQuestionDetails> Questions);

public sealed record AdminQuestionDetails(
    Guid Id,
    int Number,
    string Type,
    string DefinitionJson,
    IReadOnlyList<string> AcceptedAnswers,
    bool MissingAnswerKey);

public sealed record AdminAnswerKeyUpdate(Guid QuestionId, IReadOnlyList<string> AcceptedAnswers);

public sealed record AdminAnswerKeyUpdateResult(string Outcome, IReadOnlyList<string> Errors, IReadOnlyList<string> ValidationErrors);

public sealed record AdminPublishResult(string Outcome, string? ContentHash, IReadOnlyList<string> Errors);

public sealed record AdminDeleteResult(string Outcome, IReadOnlyList<string> Errors);

public sealed class CatalogAdminService(CatalogDbContext dbContext)
{
    public async Task<IReadOnlyList<AdminExamSummary>> GetAllExamsAsync(CancellationToken cancellationToken)
    {
        var versions = await dbContext.ExamVersions
            .AsNoTracking()
            .Include(version => version.Exam)
            .Include(version => version.Sections)
                .ThenInclude(section => section.Parts)
                .ThenInclude(part => part.QuestionGroups)
                .ThenInclude(group => group.Questions)
            .OrderBy(version => version.Exam.Code)
            .ThenBy(version => version.VersionNumber)
            .ToListAsync(cancellationToken);

        return versions.Select(version =>
        {
            var questions = version.Sections
                .SelectMany(section => section.Parts)
                .SelectMany(part => part.QuestionGroups)
                .SelectMany(group => group.Questions)
                .ToList();
            return new AdminExamSummary(
                version.Exam.Id,
                version.Exam.Code,
                version.Exam.Name,
                version.Id,
                version.VersionNumber,
                version.Status.ToString(),
                version.ContentHash,
                version.PublishedAt,
                questions.Count,
                questions.Count(question => IsAnswerKeyMissing(question)));
        }).ToList();
    }

    public async Task<AdminVersionDetails?> GetVersionAsync(Guid examId, Guid versionId, CancellationToken cancellationToken)
    {
        var version = await LoadVersionAsync(examId, versionId, cancellationToken);
        return version is null ? null : ProjectVersion(version);
    }

    public async Task<AdminAnswerKeyUpdateResult> UpdateAnswerKeysAsync(
        Guid examId,
        Guid versionId,
        IReadOnlyList<AdminAnswerKeyUpdate> updates,
        CancellationToken cancellationToken)
    {
        ArgumentNullException.ThrowIfNull(updates);

        var version = await LoadVersionAsync(examId, versionId, cancellationToken, tracked: true);
        if (version is null)
        {
            return new AdminAnswerKeyUpdateResult("NotFound", ["Exam version not found."], []);
        }

        if (version.Status != ExamVersionStatus.Draft)
        {
            return new AdminAnswerKeyUpdateResult("Immutable", ["A published exam version cannot be modified."], []);
        }

        var questions = version.Sections
            .SelectMany(section => section.Parts)
            .SelectMany(part => part.QuestionGroups)
            .SelectMany(group => group.Questions)
            .ToList();

        var errors = new List<string>();
        foreach (var update in updates)
        {
            var question = questions.SingleOrDefault(question => question.Id == update.QuestionId);
            if (question is null)
            {
                errors.Add($"Question {update.QuestionId} does not belong to this exam version.");
                continue;
            }

            var acceptedAnswers = update.AcceptedAnswers
                .Where(answer => !string.IsNullOrWhiteSpace(answer))
                .Select(answer => answer.Trim())
                .Distinct(StringComparer.OrdinalIgnoreCase)
                .ToList();
            if (acceptedAnswers.Count == 0 && question.Type != QuestionType.Essay)
            {
                errors.Add($"Question {question.Number} requires at least one accepted answer.");
                continue;
            }

            question.UpdateAnswerKey(JsonSerializer.Serialize(new
            {
                schemaVersion = CatalogPublication.ContentSchemaVersion,
                acceptedAnswers
            }));
        }

        if (errors.Count > 0)
        {
            return new AdminAnswerKeyUpdateResult("Rejected", errors, []);
        }

        await dbContext.SaveChangesAsync(cancellationToken);
        return new AdminAnswerKeyUpdateResult("Updated", [], []);
    }

    public async Task<AdminPublishResult> PublishAsync(Guid examId, Guid versionId, CancellationToken cancellationToken)
    {
        var version = await LoadVersionAsync(examId, versionId, cancellationToken, tracked: true);
        if (version is null)
        {
            return new AdminPublishResult("NotFound", null, ["Exam version not found."]);
        }

        if (version.Status == ExamVersionStatus.Published)
        {
            return new AdminPublishResult("Duplicate", version.ContentHash, []);
        }

        var validationErrors = CatalogPublication.Validate(version);
        if (validationErrors.Count > 0)
        {
            return new AdminPublishResult("Invalid", null, validationErrors);
        }

        CatalogPublication.Publish(version, DateTimeOffset.UtcNow);
        await dbContext.SaveChangesAsync(cancellationToken);
        return new AdminPublishResult("Published", version.ContentHash, []);
    }

    /// <summary>
    /// Deletes a draft exam version and its content graph. Published versions are immutable and
    /// can never be deleted; because attempts may only be created from a published version, a
    /// draft has no attempt or submission referencing it.
    /// </summary>
    public async Task<AdminDeleteResult> DeleteDraftAsync(Guid examId, Guid versionId, CancellationToken cancellationToken)
    {
        var version = await LoadVersionAsync(examId, versionId, cancellationToken, tracked: true);
        if (version is null)
        {
            return new AdminDeleteResult("NotFound", ["Exam version not found."]);
        }

        if (version.Status != ExamVersionStatus.Draft)
        {
            return new AdminDeleteResult("Immutable", ["A published exam version cannot be deleted."]);
        }

        dbContext.ExamVersions.Remove(version);
        var remainingVersions = await dbContext.ExamVersions
            .CountAsync(other => other.ExamId == examId && other.Id != versionId, cancellationToken);
        if (remainingVersions == 0)
        {
            dbContext.Exams.Remove(version.Exam);
        }

        await dbContext.SaveChangesAsync(cancellationToken);
        return new AdminDeleteResult("Deleted", []);
    }

    private async Task<ExamVersion?> LoadVersionAsync(
        Guid examId,
        Guid versionId,
        CancellationToken cancellationToken,
        bool tracked = false)
    {
        var query = dbContext.ExamVersions
            .Include(version => version.Exam)
            .Include(version => version.Sections)
                .ThenInclude(section => section.Parts)
                .ThenInclude(part => part.QuestionGroups)
                .ThenInclude(group => group.Questions)
            .Where(version => version.Id == versionId && version.ExamId == examId);
        if (!tracked)
        {
            query = query.AsNoTracking();
        }

        return await query.SingleOrDefaultAsync(cancellationToken);
    }

    private static AdminVersionDetails ProjectVersion(ExamVersion version) => new(
        version.Exam.Id,
        version.Exam.Code,
        version.Exam.Name,
        version.Id,
        version.VersionNumber,
        version.Status.ToString(),
        version.Sections
            .OrderBy(section => section.DisplayOrder)
            .Select(section => new AdminSectionDetails(
                section.Id,
                section.Type.ToString(),
                section.DurationSeconds,
                section.Parts
                    .OrderBy(part => part.DisplayOrder)
                    .Select(part => new AdminPartDetails(
                        part.Id,
                        part.Number,
                        part.Title,
                        part.QuestionGroups
                            .OrderBy(group => CatalogOrdering.GroupOrder(group))
                            .Select(group => new AdminGroupDetails(
                                group.Id,
                                group.Title,
                                group.Instructions,
                                group.ContentJson,
                                group.Questions
                                    .OrderBy(question => question.DisplayOrder)
                                    .Select(question => ToAdminQuestionDetails(question))
                                    .ToList()))
                            .ToList()))
                    .ToList()))
            .ToList());

    private static AdminQuestionDetails ToAdminQuestionDetails(Question question)
    {
        var acceptedAnswers = AcceptedAnswers(question);
        return new AdminQuestionDetails(
            question.Id,
            question.Number,
            question.Type.ToString(),
            question.DefinitionJson,
            acceptedAnswers,
            acceptedAnswers.Count == 0 && question.Type != QuestionType.Essay);
    }

    private static bool IsAnswerKeyMissing(Question question)
    {
        return AcceptedAnswers(question).Count == 0 && question.Type != QuestionType.Essay;
    }

    private static List<string> AcceptedAnswers(Question question)
    {
        try
        {
            using var document = JsonDocument.Parse(question.AnswerKeyJson);
            if (document.RootElement.TryGetProperty("acceptedAnswers", out var answers) &&
                answers.ValueKind == JsonValueKind.Array)
            {
                return answers.EnumerateArray()
                    .Where(answer => answer.ValueKind == JsonValueKind.String)
                    .Select(answer => answer.GetString()!)
                    .Where(answer => !string.IsNullOrWhiteSpace(answer))
                    .ToList();
            }
        }
        catch (JsonException)
        {
            return [];
        }

        return [];
    }
}
