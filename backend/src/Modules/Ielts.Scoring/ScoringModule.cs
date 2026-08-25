using Microsoft.AspNetCore.Builder;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Routing;

namespace Ielts.Scoring;

public static class ScoringModule
{
    public static IEndpointRouteBuilder MapScoringModule(this IEndpointRouteBuilder endpoints)
    {
        endpoints.MapGet("/api/scoring/status", () => Results.Ok(new { status = "scoring-module-skeleton" }))
            .RequireRateLimiting("public-api");

        return endpoints;
    }
}
