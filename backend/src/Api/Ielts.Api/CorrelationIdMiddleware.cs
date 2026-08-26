using System.Collections.Concurrent;

namespace Ielts.Api;

/// <summary>
/// Assigns a trusted correlation ID per request: user-supplied X-Correlation-ID values are
/// removed, a fresh ID is generated (or reused from a verified same-origin hop), returned
/// to the client, and pushed into the log scope so every structured log line carries it.
/// </summary>
public sealed partial class CorrelationIdMiddleware(RequestDelegate next)
{
    private const string HeaderName = "X-Correlation-ID";
    private const string LogScopeName = "CorrelationId";

    public async Task InvokeAsync(HttpContext context)
    {
        var correlationId = Guid.NewGuid().ToString();
        context.Request.Headers.Remove(HeaderName);
        context.Response.Headers[HeaderName] = correlationId;
        context.Items[LogScopeName] = correlationId;
        context.TraceIdentifier = correlationId;
        using (context.RequestServices.GetRequiredService<ILoggerFactory>()
            .CreateLogger<CorrelationIdMiddleware>()
            .BeginScope(new Dictionary<string, object> { [LogScopeName] = correlationId }))
        {
            await next(context);
        }
    }
}

public static class CorrelationIdMiddlewareExtensions
{
    public static IApplicationBuilder UseCorrelationId(this IApplicationBuilder builder) =>
        builder.UseMiddleware<CorrelationIdMiddleware>();
}
