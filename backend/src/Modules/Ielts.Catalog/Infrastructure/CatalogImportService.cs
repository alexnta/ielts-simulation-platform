using System.Text.Json;
using Ielts.Catalog.Domain;
using Microsoft.EntityFrameworkCore;

namespace Ielts.Catalog.Infrastructure;

public sealed record CatalogImportResult(
    string Outcome,
    Guid ExamId,
    Guid ExamVersionId,
    string Code,
    string Name,
    int QuestionCount);

/// <summary>
/// Imports an external source file (dataset JSON schema) as an unpublished Catalog Draft exam.
/// Shared by Development seed import and the admin HTTP import endpoint.
/// </summary>
public sealed class CatalogImportService(CatalogDbContext dbContext)
{
    public async Task<CatalogImportResult> ImportAsync(
        string? requestedCode,
        string? requestedName,
        string sourceJson,
        CancellationToken cancellationToken)
    {
        ArgumentException.ThrowIfNullOrEmpty(sourceJson);

        string sourceId;
        string sourceTitle;
        try
        {
            using var document = JsonDocument.Parse(sourceJson);
            var root = document.RootElement;
            sourceId = root.TryGetProperty("id", out var id) && id.ValueKind == JsonValueKind.String
                ? id.GetString()!
                : throw new InvalidOperationException("Source property 'id' is required.");
            sourceTitle = root.TryGetProperty("title", out var title) && title.ValueKind == JsonValueKind.String
                ? title.GetString()!
                : sourceId;
        }
        catch (JsonException exception)
        {
            throw new InvalidOperationException($"Source is not valid JSON: {exception.Message}", exception);
        }

        var code = string.IsNullOrWhiteSpace(requestedCode) ? sourceId : requestedCode.Trim();
        var name = string.IsNullOrWhiteSpace(requestedName) ? sourceTitle : requestedName.Trim();
        var existing = await dbContext.Exams
            .Include(exam => exam.Versions)
            .SingleOrDefaultAsync(exam => exam.Code == code, cancellationToken);
        if (existing is not null)
        {
            var existingVersion = existing.Versions.OrderByDescending(version => version.VersionNumber).First();
            return new CatalogImportResult(
                "Duplicate",
                existing.Id,
                existingVersion.Id,
                existing.Code,
                existing.Name,
                await CountQuestionsAsync(existingVersion.Id, cancellationToken));
        }

        var exam = CatalogDraftImport.BuildDraft(new CatalogDraftImport.DraftSource(string.Empty, code, name), sourceJson);
        if (await dbContext.Exams.AnyAsync(stored => stored.Id == exam.Id, cancellationToken))
        {
            throw new InvalidOperationException($"Exam code '{code}' is new but its deterministic identity collides with an existing exam. Choose a different code.");
        }

        dbContext.Exams.Add(exam);
        await dbContext.SaveChangesAsync(cancellationToken);

        var version = exam.Versions.Single();
        return new CatalogImportResult(
            "Imported",
            exam.Id,
            version.Id,
            exam.Code,
            exam.Name,
            version.Sections.SelectMany(section => section.Parts)
                .SelectMany(part => part.QuestionGroups)
                .SelectMany(group => group.Questions)
                .Count());
    }

    private async Task<int> CountQuestionsAsync(Guid versionId, CancellationToken cancellationToken)
    {
        return await dbContext.Questions.CountAsync(
            question => question.QuestionGroup.Part.Section.ExamVersionId == versionId,
            cancellationToken);
    }
}
