using Ielts.BuildingBlocks.Contracts;
using Ielts.Report.Domain;
using Ielts.Report.Infrastructure;
using Microsoft.AspNetCore.Builder;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Routing;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.DependencyInjection;

namespace Ielts.Report;

public static class ReportModule
{
    public static IServiceCollection AddReportModule(this IServiceCollection services, IConfiguration configuration)
    {
        var connectionString = configuration.GetConnectionString("Ielts")
            ?? throw new InvalidOperationException("ConnectionStrings:Ielts is required.");

        services.AddDbContext<ReportDbContext>(options => options.UseNpgsql(connectionString));
        services.AddSingleton<TimeProvider>(TimeProvider.System);
        services.AddScoped<ReportService>();
        services.AddScoped<IIntegrationEventConsumer, AttemptGradedConsumer>();
        services.AddScoped<IIntegrationEventConsumer, WritingMarkedConsumer>();
        services.AddHostedService<ReportPdfWorker>();
        return services;
    }

    public static async Task InitializeReportAsync(this IServiceProvider services, CancellationToken cancellationToken = default)
    {
        await using var scope = services.CreateAsyncScope();
        var dbContext = scope.ServiceProvider.GetRequiredService<ReportDbContext>();
        await dbContext.Database.MigrateAsync(cancellationToken);
    }

    public static IEndpointRouteBuilder MapReportModule(this IEndpointRouteBuilder endpoints)
    {
        endpoints.MapGet("/api/reports/status", () => Results.Ok(new { status = "report-module-ready" }))
            .RequireRateLimiting("public-api");

        endpoints.MapGet("/api/reports/attempts/{attemptId:guid}", async (
                Guid attemptId,
                ReportService reportService,
                CancellationToken cancellationToken) =>
            {
                var report = await reportService.GetReportAsync(attemptId, cancellationToken);
                return report is null ? Results.NotFound() : Results.Ok(report);
            })
            .RequireRateLimiting("public-api");

        endpoints.MapPost("/api/reports/attempts/{attemptId:guid}/pdf", async (
                Guid attemptId,
                ReportService reportService,
                CancellationToken cancellationToken) =>
            {
                var job = await reportService.EnqueuePdfJobAsync(attemptId, cancellationToken);
                return job is null
                    ? Results.NotFound(new { error = "No graded report exists for this attempt." })
                    : Results.Accepted($"/api/reports/pdf/{job.Id}", ToJobView(job));
            })
            .RequireRateLimiting("public-api");

        endpoints.MapGet("/api/reports/pdf/{jobId:guid}", async (
                Guid jobId,
                ReportService reportService,
                CancellationToken cancellationToken) =>
            {
                var job = await reportService.GetPdfJobAsync(jobId, cancellationToken);
                return job is null ? Results.NotFound() : Results.Ok(ToJobView(job));
            })
            .RequireRateLimiting("public-api");

        endpoints.MapGet("/api/reports/pdf/{jobId:guid}/file", async (
                Guid jobId,
                ReportService reportService,
                CancellationToken cancellationToken) =>
            {
                var job = await reportService.GetPdfJobAsync(jobId, cancellationToken);
                if (job is null)
                {
                    return Results.NotFound();
                }

                if (job.Status != ReportPdfJobStatus.Completed || job.Pdf is not { Length: > 0 } pdf)
                {
                    return Results.Conflict(new { error = "The PDF for this job is not ready.", status = job.Status.ToString() });
                }

                return Results.File(pdf, "application/pdf", $"ielts-report-{job.AttemptId}.pdf");
            })
            .RequireRateLimiting("public-api");

        return endpoints;
    }

    private static object ToJobView(ReportPdfJob job) => new
    {
        jobId = job.Id,
        attemptId = job.AttemptId,
        status = job.Status.ToString(),
        createdAtUtc = job.CreatedAtUtc,
        completedAtUtc = job.CompletedAtUtc,
        error = job.Error
    };
}
