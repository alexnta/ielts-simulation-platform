using Microsoft.AspNetCore.Builder;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Routing;

namespace Ielts.Attempt;

public static class AttemptModule
{
    public static IEndpointRouteBuilder MapAttemptModule(this IEndpointRouteBuilder endpoints)
    {
        endpoints.MapGet("/api/attempts/status", () => Results.Ok(new { status = "attempt-module-skeleton" }))
            .RequireRateLimiting("public-api");

        return endpoints;
    }
}
