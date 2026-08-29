using Microsoft.AspNetCore.Builder;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Routing;
using Ielts.Attempt.Infrastructure;
using Ielts.Attempt.Domain;
using Ielts.BuildingBlocks.Outbox;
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
        services.AddScoped<TestSessionService>();
        services.AddKeyedScoped<IOutboxStore, AttemptOutboxStore>(AttemptOutboxStore.StoreKey);
        services.AddOutboxDispatcher(configuration, AttemptOutboxStore.StoreKey);
        services.Add(ServiceDescriptor.Singleton(typeof(AttemptRedisBuffer), serviceProvider =>
            (object)AttemptRedisBuffer.CreateAsync(
                serviceProvider.GetRequiredService<IConfiguration>().GetConnectionString("Redis")).GetAwaiter().GetResult()));
        services.AddScoped<AttemptBufferFlusher>();
        services.AddHostedService<AttemptBufferFlushWorker>();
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
                try
                {
                    var result = await attemptService.SaveAnswersAsync(
                        attemptId,
                        new SaveAnswersCommand(
                            request.ClientInstanceId,
                            request.Sequence,
                            request.AnswerMutations.Select(item => new AnswerMutation(item.QuestionId, item.Value)).ToList(),
                            request.ReviewMutations.Select(item => new ReviewMutation(item.QuestionId, item.IsFlagged)).ToList()),
                        cancellationToken);
                    if (result is null)
                    {
                        return Results.NotFound();
                    }

                    return result.Outcome is "Stale" or "Rejected"
                        ? Results.Conflict(result)
                        : Results.Ok(result);
                }
                catch (ArgumentException exception)
                {
                    return Results.BadRequest(new { error = exception.Message });
                }
            })
            .RequireRateLimiting("public-api");

        endpoints.MapPost("/api/attempts/{attemptId:guid}/submit", async (
                Guid attemptId,
                SubmitAttemptRequest request,
                AttemptService attemptService,
                CancellationToken cancellationToken) =>
            {
                if (string.IsNullOrWhiteSpace(request.IdempotencyKey) || request.IdempotencyKey.Length > 128)
                {
                    return Results.BadRequest(new { error = "Idempotency key must contain 1-128 characters." });
                }

                var result = await attemptService.SubmitAsync(
                    attemptId,
                    new SubmitAttemptCommand(request.IdempotencyKey),
                    cancellationToken);
                if (result is null)
                {
                    return Results.NotFound();
                }

                return result.Outcome is "Conflict" or "Rejected"
                    ? Results.Conflict(result)
                    : Results.Ok(result);
            })
            .RequireRateLimiting("public-api");

        endpoints.MapPost("/api/test-sessions", async (
                CreateTestSessionCommand command,
                TestSessionService sessions,
                CancellationToken cancellationToken) =>
            {
                try
                {
                    var view = await sessions.CreateAsync(command, cancellationToken);
                    return view is null
                        ? Results.BadRequest(new { error = "The exam version has none of the requested sections." })
                        : Results.Ok(view);
                }
                catch (ArgumentException exception)
                {
                    return Results.BadRequest(new { error = exception.Message });
                }
            })
            .RequireRateLimiting("public-api");

        endpoints.MapGet("/api/test-sessions/{sessionId:guid}", async (
                Guid sessionId,
                TestSessionService sessions,
                CancellationToken cancellationToken) =>
            {
                var view = await sessions.GetAsync(sessionId, cancellationToken);
                return view is null ? Results.NotFound() : Results.Ok(view);
            })
            .RequireRateLimiting("public-api");

        endpoints.MapPost("/api/test-sessions/{sessionId:guid}/advance", async (
                Guid sessionId,
                TestSessionService sessions,
                CancellationToken cancellationToken) =>
            {
                var view = await sessions.AdvanceAsync(sessionId, cancellationToken);
                return view is null ? Results.NotFound() : Results.Ok(view);
            })
            .RequireRateLimiting("public-api");

        endpoints.MapGet("/api/attempts/status", () => Results.Ok(new { status = "attempt-module-ready" }))
            .RequireRateLimiting("public-api");

        return endpoints;
    }
}

public sealed record CreateAttemptRequest(Guid ExamId, Guid ExamVersionId, string? CandidateName, string? SectionType);

public sealed record SaveAnswersRequest(
    string ClientInstanceId,
    long Sequence,
    IReadOnlyList<AnswerMutationRequest> AnswerMutations,
    IReadOnlyList<ReviewMutationRequest> ReviewMutations);

public sealed record AnswerMutationRequest(Guid QuestionId, System.Text.Json.JsonElement Value);

public sealed record ReviewMutationRequest(Guid QuestionId, bool IsFlagged);

public sealed record SubmitAttemptRequest(string IdempotencyKey);
