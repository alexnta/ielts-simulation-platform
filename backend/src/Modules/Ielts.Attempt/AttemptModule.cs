using Microsoft.AspNetCore.Builder;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Routing;
using Ielts.Attempt.Infrastructure;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.EntityFrameworkCore;

namespace Ielts.Attempt;

public static class AttemptModule
{
    public static IServiceCollection AddAttemptModule(this IServiceCollection services, IConfiguration configuration)
    {
        var connectionString = configuration.GetConnectionString("Ielts")
            ?? throw new InvalidOperationException("ConnectionStrings:Ielts is required.");

        services.AddDbContext<AttemptDbContext>(options => options.UseNpgsql(connectionString));
        services.AddSingleton<TimeProvider>(TimeProvider.System);
        services.AddScoped<AttemptService>();
        return services;
    }

    public static async Task InitializeAttemptAsync(this IServiceProvider services, CancellationToken cancellationToken = default)
    {
        await using var scope = services.CreateAsyncScope();
        var dbContext = scope.ServiceProvider.GetRequiredService<AttemptDbContext>();
        await dbContext.Database.MigrateAsync(cancellationToken);
    }

    public static IEndpointRouteBuilder MapAttemptModule(this IEndpointRouteBuilder endpoints)
    {
        endpoints.MapPost("/api/attempts", async (
                CreateAttemptRequest request,
                AttemptService attemptService,
                CancellationToken cancellationToken) =>
            {
                var result = await attemptService.CreateAsync(
                    new CreateAttemptCommand(request.ExamId, request.ExamVersionId, request.CandidateName, request.SectionType),
                    cancellationToken);
                return result is null ? Results.NotFound() : Results.Ok(result);
            })
            .RequireRateLimiting("public-api");

        endpoints.MapPost("/api/attempts/{attemptId:guid}/start", async (
                Guid attemptId,
                AttemptService attemptService,
                CancellationToken cancellationToken) =>
            {
                var result = await attemptService.StartAsync(attemptId, cancellationToken);
                return result is null ? Results.NotFound() : Results.Ok(result);
            })
            .RequireRateLimiting("public-api");

        endpoints.MapGet("/api/attempts/{attemptId:guid}", async (
                Guid attemptId,
                AttemptService attemptService,
                CancellationToken cancellationToken) =>
            {
                var result = await attemptService.GetAsync(attemptId, cancellationToken);
                return result is null ? Results.NotFound() : Results.Ok(result);
            })
            .RequireRateLimiting("public-api");

        endpoints.MapPost("/api/attempts/{attemptId:guid}/answers/batch", async (
                Guid attemptId,
                SaveAnswersRequest request,
                AttemptService attemptService,
                CancellationToken cancellationToken) =>
            {
                var result = await attemptService.SaveAnswersAsync(
                    attemptId,
                    new SaveAnswersCommand(request.Sequence, request.Answers),
                    cancellationToken);
                return result is null ? Results.NotFound() : Results.Ok(result);
            })
            .RequireRateLimiting("public-api");

        endpoints.MapGet("/api/attempts/status", () => Results.Ok(new { status = "attempt-module-ready" }))
            .RequireRateLimiting("public-api");

        return endpoints;
    }
}

public sealed record CreateAttemptRequest(Guid ExamId, Guid ExamVersionId, string? CandidateName, string? SectionType);

public sealed record SaveAnswersRequest(long Sequence, Dictionary<string, string> Answers);
