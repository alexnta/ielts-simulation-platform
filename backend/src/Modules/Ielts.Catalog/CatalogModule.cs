using Microsoft.AspNetCore.Builder;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Routing;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.EntityFrameworkCore;
using Ielts.BuildingBlocks.Contracts;
using Ielts.Catalog.Infrastructure;

namespace Ielts.Catalog;

public static class CatalogModule
{
    public static IServiceCollection AddCatalogModule(this IServiceCollection services, IConfiguration configuration)
    {
        var connectionString = configuration.GetConnectionString("Ielts")
            ?? throw new InvalidOperationException("ConnectionStrings:Ielts is required.");

        services.AddDbContext<CatalogDbContext>(options => options.UseNpgsql(connectionString));
        services.AddScoped<CatalogReadService>();
        services.AddScoped<ICatalogExamSnapshotProvider>(services => services.GetRequiredService<CatalogReadService>());
        return services;
    }

    public static async Task InitializeCatalogAsync(this IServiceProvider services, CancellationToken cancellationToken = default)
    {
        await using var scope = services.CreateAsyncScope();
        var dbContext = scope.ServiceProvider.GetRequiredService<CatalogDbContext>();
        await dbContext.Database.MigrateAsync(cancellationToken);
        var configuration = scope.ServiceProvider.GetRequiredService<IConfiguration>();
        await CatalogSeedData.SeedAsync(dbContext, configuration, cancellationToken);
    }

    public static IEndpointRouteBuilder MapCatalogModule(this IEndpointRouteBuilder endpoints)
    {
        endpoints.MapGet("/api/catalog/status", () => Results.Ok(new { status = "catalog-module-ready" }))
            .RequireRateLimiting("public-api");

        endpoints.MapGet("/api/catalog/exams", async (CatalogReadService catalog, CancellationToken cancellationToken) =>
                Results.Ok(await catalog.GetPublishedExamsAsync(cancellationToken)))
            .RequireRateLimiting("public-api");

        endpoints.MapGet("/api/catalog/exams/{examId:guid}/versions/{versionId:guid}", async (
                Guid examId,
                Guid versionId,
                CatalogReadService catalog,
                CancellationToken cancellationToken) =>
            {
                var result = await catalog.GetPublishedVersionAsync(examId, versionId, cancellationToken);
                return result is null ? Results.NotFound() : Results.Ok(result);
            })
            .RequireRateLimiting("public-api");

        return endpoints;
    }
}
