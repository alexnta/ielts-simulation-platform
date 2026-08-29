using System.Security.Claims;
using Ielts.BuildingBlocks.Contracts;
using Ielts.BuildingBlocks.Outbox;
using Ielts.Scoring.Infrastructure;
using Microsoft.AspNetCore.Builder;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Routing;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.DependencyInjection;

namespace Ielts.Scoring;

public static class ScoringModule
{
    public static IServiceCollection AddScoringModule(this IServiceCollection services, IConfiguration configuration)
    {
        var connectionString = configuration.GetConnectionString("Ielts")
            ?? throw new InvalidOperationException("ConnectionStrings:Ielts is required.");

        services.AddDbContext<ScoringDbContext>(options => options.UseNpgsql(connectionString));
        services.AddSingleton<TimeProvider>(TimeProvider.System);
        services.AddScoped<ScoringService>();
        services.AddScoped<WritingMarkingService>();
        services.AddScoped<IIntegrationEventConsumer, AttemptSubmittedConsumer>();
        services.AddKeyedScoped<IOutboxStore, ScoringOutboxStore>(ScoringOutboxStore.StoreKey);
        services.AddOutboxDispatcher(configuration, ScoringOutboxStore.StoreKey);
        return services;
    }

    public static async Task InitializeScoringAsync(this IServiceProvider services, CancellationToken cancellationToken = default)
    {
        await using var scope = services.CreateAsyncScope();
        var dbContext = scope.ServiceProvider.GetRequiredService<ScoringDbContext>();
        await dbContext.Database.MigrateAsync(cancellationToken);
    }

    /// <summary>
    /// Marking is editorial work, so the queue sits behind the same CatalogEditor policy that
    /// guards content editing; only the essay text and the marker's own bands are exposed.
    /// </summary>
    private static void MapWritingMarkingEndpoints(IEndpointRouteBuilder endpoints)
    {
        endpoints.MapGet("/api/admin/marking/writing", async (
                string? status,
                WritingMarkingService marking,
                CancellationToken cancellationToken) =>
            {
                var items = await marking.GetQueueAsync(status, cancellationToken);
                return Results.Ok(new { items });
            })
            .RequireAuthorization(AdminPolicies.CatalogEditorPolicy)
            .RequireRateLimiting("public-api");

        endpoints.MapGet("/api/admin/marking/writing/{id:guid}", async (
                Guid id,
                WritingMarkingService marking,
                CancellationToken cancellationToken) =>
            {
                var submission = await marking.GetAsync(id, cancellationToken);
                return submission is null ? Results.NotFound() : Results.Ok(submission);
            })
            .RequireAuthorization(AdminPolicies.CatalogEditorPolicy)
            .RequireRateLimiting("public-api");

        endpoints.MapPut("/api/admin/marking/writing/{id:guid}", async (
                Guid id,
                WritingMarkCommand command,
                ClaimsPrincipal user,
                WritingMarkingService marking,
                CancellationToken cancellationToken) =>
            {
                var markedBy = user.FindFirstValue("email") ?? user.FindFirstValue(ClaimTypes.Email) ?? "unknown";
                var result = await marking.MarkAsync(id, command, markedBy, cancellationToken);
                return result.Outcome switch
                {
                    "Marked" => Results.Ok(result),
                    "NotFound" => Results.NotFound(new { error = result.Errors[0] }),
                    _ => Results.Json(new { outcome = result.Outcome, errors = result.Errors }, statusCode: StatusCodes.Status400BadRequest)
                };
            })
            .RequireAuthorization(AdminPolicies.CatalogEditorPolicy)
            .RequireRateLimiting("public-api");
    }

    public static IEndpointRouteBuilder MapScoringModule(this IEndpointRouteBuilder endpoints)
    {
        endpoints.MapGet("/api/scoring/status", () => Results.Ok(new { status = "scoring-module-ready" }))
            .RequireRateLimiting("public-api");

        MapWritingMarkingEndpoints(endpoints);
        return endpoints;
    }
}
