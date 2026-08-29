using System.Net;
using System.Text.Json;
using Ielts.BuildingBlocks.Contracts;
using Ielts.Catalog.Infrastructure;
using Microsoft.AspNetCore.Builder;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Routing;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.EntityFrameworkCore;

namespace Ielts.Catalog;

public static class CatalogModule
{
    public static IServiceCollection AddCatalogModule(this IServiceCollection services, IConfiguration configuration)
    {
        var connectionString = configuration.GetConnectionString("Ielts")
            ?? throw new InvalidOperationException("ConnectionStrings:Ielts is required.");

        services.AddDbContext<CatalogDbContext>(options => options.UseNpgsql(connectionString));
        services.AddScoped<CatalogReadService>();
        services.AddScoped<CatalogImportService>();
        services.AddScoped<CatalogAdminService>();
        services.AddScoped<ICatalogExamSnapshotProvider>(services => services.GetRequiredService<CatalogReadService>());
        services.AddScoped<ICatalogAnswerKeyProvider, CatalogAnswerKeyService>();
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

        MapAdminCatalogEndpoints(endpoints);

        return endpoints;
    }

    private static void MapAdminCatalogEndpoints(IEndpointRouteBuilder endpoints)
    {
        endpoints.MapPost("/api/admin/catalog/imports", async (
                JsonElement body,
                CatalogImportService importer,
                CancellationToken cancellationToken) =>
            {
                var sourceJson = ReadImportSource(body);
                if (sourceJson is null)
                {
                    return Results.BadRequest(new { error = "Body must contain 'source' (object) or 'sourceJson' (string)." });
                }

                try
                {
                    var result = await importer.ImportAsync(
                        ReadOptionalString(body, "examCode"),
                        ReadOptionalString(body, "examName"),
                        sourceJson,
                        cancellationToken);
                    return result.Outcome == "Imported"
                        ? Results.Created($"/api/admin/catalog/exams/{result.ExamId}/versions/{result.ExamVersionId}", result)
                        : Results.Ok(result);
                }
                catch (InvalidOperationException exception)
                {
                    return Results.BadRequest(new { error = exception.Message });
                }
            })
            .RequireAuthorization(AdminPolicies.CatalogEditorPolicy)
            .RequireRateLimiting("public-api");

        endpoints.MapGet("/api/admin/catalog/exams", async (
                CatalogAdminService catalog,
                CancellationToken cancellationToken) =>
            {
                var exams = await catalog.GetAllExamsAsync(cancellationToken);
                return Results.Ok(new { exams });
            })
            .RequireAuthorization(AdminPolicies.CatalogEditorPolicy)
            .RequireRateLimiting("public-api");

        endpoints.MapGet("/api/admin/catalog/exams/{examId:guid}/versions/{versionId:guid}", async (
                Guid examId,
                Guid versionId,
                CatalogAdminService catalog,
                CancellationToken cancellationToken) =>
            {
                var details = await catalog.GetVersionAsync(examId, versionId, cancellationToken);
                if (details is null)
                {
                    return Results.NotFound();
                }

                return details.Status == "Draft"
                    ? Results.Ok(details)
                    : Results.Json(new { error = "Answer keys are only exposed for draft versions." }, statusCode: StatusCodes.Status403Forbidden);
            })
            .RequireAuthorization(AdminPolicies.CatalogEditorPolicy)
            .RequireRateLimiting("public-api");

        endpoints.MapPut("/api/admin/catalog/exams/{examId:guid}/versions/{versionId:guid}/answer-keys", async (
                Guid examId,
                Guid versionId,
                JsonElement body,
                CatalogAdminService catalog,
                CancellationToken cancellationToken) =>
            {
                if (!body.TryGetProperty("answers", out var answersElement) || answersElement.ValueKind != JsonValueKind.Array)
                {
                    return Results.BadRequest(new { error = "Body must contain an 'answers' array." });
                }

                var updates = answersElement.EnumerateArray().Select(ToAnswerKeyUpdate).ToList();
                var result = await catalog.UpdateAnswerKeysAsync(examId, versionId, updates, cancellationToken);
                return result.Outcome switch
                {
                    "Updated" => Results.Ok(result),
                    "NotFound" => Results.NotFound(new { error = result.Errors[0] }),
                    "Immutable" => Results.Json(new { outcome = result.Outcome, errors = result.Errors }, statusCode: StatusCodes.Status403Forbidden),
                    _ => Results.Json(new { outcome = result.Outcome, errors = result.Errors }, statusCode: StatusCodes.Status400BadRequest)
                };
            })
            .RequireAuthorization(AdminPolicies.CatalogEditorPolicy)
            .RequireRateLimiting("public-api");

        endpoints.MapPost("/api/admin/catalog/exams/{examId:guid}/versions/{versionId:guid}/publish", async (
                Guid examId,
                Guid versionId,
                CatalogAdminService catalog,
                CancellationToken cancellationToken) =>
            {
                var result = await catalog.PublishAsync(examId, versionId, cancellationToken);
                return result.Outcome switch
                {
                    "Published" or "Duplicate" => Results.Ok(result),
                    "NotFound" => Results.NotFound(new { error = result.Errors[0] }),
                    _ => Results.Json(new { outcome = result.Outcome, errors = result.Errors }, statusCode: (int)HttpStatusCode.UnprocessableEntity)
                };
            })
            .RequireAuthorization(AdminPolicies.Admin)
            .RequireRateLimiting("public-api");

        endpoints.MapDelete("/api/admin/catalog/exams/{examId:guid}/versions/{versionId:guid}", async (
                Guid examId,
                Guid versionId,
                CatalogAdminService catalog,
                CancellationToken cancellationToken) =>
            {
                var result = await catalog.DeleteDraftAsync(examId, versionId, cancellationToken);
                return result.Outcome switch
                {
                    "Deleted" => Results.Ok(result),
                    "NotFound" => Results.NotFound(new { error = result.Errors[0] }),
                    _ => Results.Json(new { outcome = result.Outcome, errors = result.Errors }, statusCode: StatusCodes.Status403Forbidden)
                };
            })
            .RequireAuthorization(AdminPolicies.Admin)
            .RequireRateLimiting("public-api");
    }

    private static string? ReadImportSource(JsonElement body)
    {
        if (body.TryGetProperty("source", out var source) && source.ValueKind == JsonValueKind.Object)
        {
            return source.GetRawText();
        }

        if (body.TryGetProperty("sourceJson", out var sourceJson) && sourceJson.ValueKind == JsonValueKind.String)
        {
            var value = sourceJson.GetString();
            return string.IsNullOrWhiteSpace(value) ? null : value;
        }

        return null;
    }

    private static string? ReadOptionalString(JsonElement body, string propertyName) =>
        body.TryGetProperty(propertyName, out var value) && value.ValueKind == JsonValueKind.String
            ? value.GetString()
            : null;

    private static Infrastructure.AdminAnswerKeyUpdate ToAnswerKeyUpdate(JsonElement element) => new(
        element.GetProperty("questionId").GetGuid(),
        element.TryGetProperty("acceptedAnswers", out var answers) && answers.ValueKind == JsonValueKind.Array
            ? answers.EnumerateArray().Select(answer => answer.GetString() ?? string.Empty).ToList()
            : []);
}
