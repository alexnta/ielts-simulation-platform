using System.Text.Json;
using Ielts.BuildingBlocks.Contracts;
using Ielts.Report.Domain;
using Microsoft.EntityFrameworkCore;

namespace Ielts.Report.Infrastructure;

/// <summary>
/// The candidate-facing report. Objective fields keep their original names so existing clients
/// are unaffected; `writing` is null until a marker has finished every Writing task.
/// </summary>
public sealed record AttemptReportResponse(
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
    IReadOnlyList<GradedQuestionOutcomeV1> Questions,
    JsonElement? Writing);

public sealed class ReportService(ReportDbContext dbContext)
{
    public async Task<AttemptReportResponse?> GetReportAsync(Guid attemptId, CancellationToken cancellationToken)
    {
        var report = await dbContext.AttemptReports
            .AsNoTracking()
            .SingleOrDefaultAsync(item => item.Id == attemptId, cancellationToken);
        if (report is null)
        {
            return null;
        }

        var objective = JsonSerializer.Deserialize<GradedAttemptResultV1>(report.ResultJson);
        if (objective is null)
        {
            return null;
        }

        JsonElement? writing = null;
        if (!string.IsNullOrWhiteSpace(report.WritingMarkJson))
        {
            using var document = JsonDocument.Parse(report.WritingMarkJson);
            writing = document.RootElement.Clone();
        }

        return new AttemptReportResponse(
            objective.SchemaVersion,
            objective.AttemptId,
            objective.ExamId,
            objective.ExamVersionId,
            objective.SectionType,
            objective.ContentHash,
            objective.CorrectCount,
            objective.ObjectiveQuestionCount,
            objective.AnsweredCount,
            objective.Band,
            objective.BandConversionVersion,
            objective.IsBandProvisional,
            objective.GradedAtUtc,
            objective.Questions,
            writing);
    }

    public async Task<ReportPdfJob?> EnqueuePdfJobAsync(Guid attemptId, CancellationToken cancellationToken)
    {
        var reportExists = await dbContext.AttemptReports
            .AsNoTracking()
            .AnyAsync(item => item.Id == attemptId, cancellationToken);
        if (!reportExists)
        {
            return null;
        }

        var activeJob = await dbContext.PdfJobs
            .Where(job => job.AttemptId == attemptId && job.Status != ReportPdfJobStatus.Failed)
            .OrderByDescending(job => job.CreatedAtUtc)
            .FirstOrDefaultAsync(cancellationToken);
        if (activeJob is { Status: not ReportPdfJobStatus.Failed })
        {
            return activeJob;
        }

        var job = new ReportPdfJob(Guid.NewGuid(), attemptId, DateTimeOffset.UtcNow);
        dbContext.PdfJobs.Add(job);
        await dbContext.SaveChangesAsync(cancellationToken);
        return job;
    }

    public async Task<ReportPdfJob?> GetPdfJobAsync(Guid jobId, CancellationToken cancellationToken) =>
        await dbContext.PdfJobs.AsNoTracking().SingleOrDefaultAsync(job => job.Id == jobId, cancellationToken);
}
