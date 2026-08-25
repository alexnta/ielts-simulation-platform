using Microsoft.AspNetCore.Builder;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Routing;

namespace Ielts.Catalog;

public static class CatalogModule
{
    public static IEndpointRouteBuilder MapCatalogModule(this IEndpointRouteBuilder endpoints)
    {
        endpoints.MapGet("/api/catalog/status", () => Results.Ok(new { status = "catalog-module-skeleton" }))
            .RequireRateLimiting("public-api");

        return endpoints;
    }
}
