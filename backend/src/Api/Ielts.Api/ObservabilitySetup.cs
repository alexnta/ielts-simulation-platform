using OpenTelemetry.Exporter;
using OpenTelemetry.Logs;
using OpenTelemetry.Metrics;
using OpenTelemetry.Resources;
using OpenTelemetry.Trace;

namespace Ielts.Api;

/// <summary>
/// OpenTelemetry baseline (PLAT-012): ASP.NET Core and HTTP client instrumentation,
/// runtime metrics, and OTLP export. Everything is opt-in so local runs and integration
/// tests only pay the cost when OpenTelemetry:Enabled is true. Answer payloads, writing
/// content, and JWTs are never recorded.
/// </summary>
public static class ObservabilitySetup
{
    public static WebApplicationBuilder AddPlatformObservability(this WebApplicationBuilder builder)
    {
        if (!builder.Configuration.GetValue("OpenTelemetry:Enabled", false))
        {
            return builder;
        }

        var serviceName = builder.Configuration.GetValue("OpenTelemetry:ServiceName", "ielts-api");
        var serviceVersion = builder.Configuration.GetValue("OpenTelemetry:ServiceVersion", "0.1.0");

        builder.Logging.AddOpenTelemetry(options =>
        {
            options.IncludeScopes = true;
            options.AddOtlpExporter();
        });

        builder.Services.AddOpenTelemetry()
            .ConfigureResource(resource => resource
                .AddService(serviceName: serviceName, serviceVersion: serviceVersion))
            .WithTracing(tracing => tracing
                .AddAspNetCoreInstrumentation(options =>
                {
                    options.RecordException = true;
                    options.EnrichWithHttpRequest = (activity, request) =>
                        activity.SetTag("http.scheme", request.Scheme);
                })
                .AddHttpClientInstrumentation()
                .AddOtlpExporter())
            .WithMetrics(metrics => metrics
                .AddAspNetCoreInstrumentation()
                .AddHttpClientInstrumentation()
                .AddRuntimeInstrumentation()
                .AddOtlpExporter());

        return builder;
    }
}
