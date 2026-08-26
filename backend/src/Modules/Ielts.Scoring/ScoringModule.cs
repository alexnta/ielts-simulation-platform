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
        services.AddScoped<IIntegrationEventConsumer, AttemptSubmittedConsumer>();
        services.AddKeyedScoped<IOutboxStore, ScoringOutboxStore>("scoring");
        services.AddOutboxDispatcher(configuration, "scoring");
        return services;
    }

    public static async Task InitializeScoringAsync(this IServiceProvider services, CancellationToken cancellationToken = default)
    {
        await using var scope = services.CreateAsyncScope();
        var dbContext = scope.ServiceProvider.GetRequiredService<ScoringDbContext>();
        await dbContext.Database.MigrateAsync(cancellationToken);
    }

    public static IEndpointRouteBuilder MapScoringModule(this IEndpointRouteBuilder endpoints)
    {
        endpoints.MapGet("/api/scoring/status", () => Results.Ok(new { status = "scoring-module-ready" }))
            .RequireRateLimiting("public-api");

        return endpoints;
    }
}
