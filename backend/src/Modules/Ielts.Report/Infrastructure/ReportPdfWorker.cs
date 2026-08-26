using System.Text.Json;
using Ielts.BuildingBlocks.Contracts;
using Ielts.Report.Domain;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.Hosting;
using Microsoft.Extensions.Logging;

namespace Ielts.Report.Infrastructure;

public sealed partial class ReportPdfWorker(
    IServiceProvider serviceProvider,
    TimeProvider timeProvider,
    ILogger<ReportPdfWorker> logger) : BackgroundService
{
    protected override async Task ExecuteAsync(CancellationToken stoppingToken)
    {
        while (!stoppingToken.IsCancellationRequested)
        {
            try
            {
                var processed = await ProcessNextJobAsync(stoppingToken);
                if (processed == 0)
                {
                    await Task.Delay(TimeSpan.FromSeconds(2), stoppingToken);
                }
            }
            catch (OperationCanceledException) when (stoppingToken.IsCancellationRequested)
            {
                break;
            }
            catch (Exception exception)
            {
                LogPollFailed(logger, exception);
                await Task.Delay(TimeSpan.FromSeconds(5), stoppingToken);
            }
        }
    }

    private async Task<int> ProcessNextJobAsync(CancellationToken cancellationToken)
    {
        await using var scope = serviceProvider.CreateAsyncScope();
        var dbContext = scope.ServiceProvider.GetRequiredService<ReportDbContext>();
        var job = await dbContext.PdfJobs
            .FromSqlInterpolated($"""
                SELECT * FROM report.pdf_jobs
                WHERE "Status" = 1
                ORDER BY "CreatedAtUtc"
                LIMIT 1
                FOR UPDATE SKIP LOCKED
                """)
            .SingleOrDefaultAsync(cancellationToken);
        if (job is null)
        {
            return 0;
        }

        var now = timeProvider.GetUtcNow();
        job.Start(now);
        await dbContext.SaveChangesAsync(cancellationToken);
        try
        {
            var report = await dbContext.AttemptReports
                .AsNoTracking()
                .SingleOrDefaultAsync(item => item.Id == job.AttemptId, cancellationToken);
            if (report is null)
            {
                job.Fail(timeProvider.GetUtcNow(), $"No graded report exists for attempt {job.AttemptId}.");
                await dbContext.SaveChangesAsync(cancellationToken);
                return 1;
            }

            var graded = JsonSerializer.Deserialize<GradedAttemptResultV1>(report.ResultJson)
                ?? throw new InvalidOperationException("Graded result JSON is invalid.");
            var pdf = ReportPdfWriter.Write(BuildDocument(graded));
            job.Complete(timeProvider.GetUtcNow(), pdf);
            await dbContext.SaveChangesAsync(cancellationToken);
            LogJobCompleted(logger, job.Id, job.AttemptId);
        }
        catch (Exception exception)
        {
            LogJobFailed(logger, exception, job.Id);
            job.Fail(timeProvider.GetUtcNow(), exception.Message);
            await dbContext.SaveChangesAsync(cancellationToken);
        }

        return 1;
    }

    internal static ReportPdfDocument BuildDocument(GradedAttemptResultV1 graded)
    {
        var blocks = new List<PdfBlock>
        {
            PdfBlock.Heading("IELTS Practice Score Report"),
            PdfBlock.Label($"Attempt: {graded.AttemptId}"),
            PdfBlock.Label($"Section: {graded.SectionType}"),
            PdfBlock.Label($"Exam version: {graded.ExamVersionId}"),
            PdfBlock.Label($"Submitted and graded on: {graded.GradedAtUtc:yyyy-MM-dd HH:mm} UTC"),
            PdfBlock.Subheading("Scores"),
            PdfBlock.Label($"Correct answers: {graded.CorrectCount} of {graded.ObjectiveQuestionCount} objective questions"),
            PdfBlock.Label($"Questions answered: {graded.AnsweredCount}")
        };
        if (graded.Band is { } band)
        {
            blocks.Add(PdfBlock.Label($"Band: {band:0.0}"));
            if (graded.IsBandProvisional)
            {
                blocks.Add(PdfBlock.Label(
                    $"Band conversion version {graded.BandConversionVersion} is provisional practice feedback, not an official IELTS result."));
            }
        }
        else
        {
            blocks.Add(PdfBlock.Label("Band: pending manual evaluation."));
        }

        blocks.Add(PdfBlock.Subheading("Question outcomes"));
        foreach (var question in graded.Questions)
        {
            var status = question.Outcome switch
            {
                "Correct" => "correct",
                "Incorrect" => "incorrect",
                "PendingManual" => "pending manual evaluation",
                _ => "not answered"
            };
            blocks.Add(PdfBlock.Row($"Question {question.Number} ({question.Type}): {status}"));
        }

        return new ReportPdfDocument(blocks);
    }

    [LoggerMessage(Level = LogLevel.Error, Message = "Report PDF worker poll failed.")]
    private static partial void LogPollFailed(ILogger logger, Exception exception);

    [LoggerMessage(Level = LogLevel.Information, Message = "Report PDF job {JobId} completed for attempt {AttemptId}.")]
    private static partial void LogJobCompleted(ILogger logger, Guid jobId, Guid attemptId);

    [LoggerMessage(Level = LogLevel.Error, Message = "Report PDF job {JobId} failed.")]
    private static partial void LogJobFailed(ILogger logger, Exception exception, Guid jobId);
}
