using System.Text.Json;
using Ielts.BuildingBlocks.Contracts;
using Ielts.Report.Domain;
using Microsoft.EntityFrameworkCore;

namespace Ielts.Report.Infrastructure;

public sealed class ReportService(ReportDbContext dbContext)
{
    public async Task<GradedAttemptResultV1?> GetReportAsync(Guid attemptId, CancellationToken cancellationToken)
    {
        var report = await dbContext.AttemptReports
            .AsNoTracking()
            .SingleOrDefaultAsync(item => item.Id == attemptId, cancellationToken);
        return report is null
            ? null
            : JsonSerializer.Deserialize<GradedAttemptResultV1>(report.ResultJson);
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
