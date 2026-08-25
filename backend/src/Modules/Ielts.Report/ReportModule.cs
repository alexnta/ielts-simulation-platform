using Microsoft.AspNetCore.Builder;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Routing;

namespace Ielts.Report;

public static class ReportModule
{
    public static IEndpointRouteBuilder MapReportModule(this IEndpointRouteBuilder endpoints)
    {
        endpoints.MapGet("/api/reports/status", () => Results.Ok(new { status = "report-module-skeleton" }))
            .RequireRateLimiting("public-api");

        return endpoints;
    }
}
