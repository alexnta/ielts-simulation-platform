using System.Threading.RateLimiting;
using Ielts.Attempt;
using Ielts.Catalog;
using Ielts.Report;
using Ielts.Scoring;
using Microsoft.AspNetCore.RateLimiting;

var builder = WebApplication.CreateBuilder(args);

builder.Services.AddCatalogModule(builder.Configuration);
builder.Services.AddAttemptModule(builder.Configuration);
builder.Services.AddCors(options => options.AddDefaultPolicy(policy =>
    policy.AllowAnyOrigin().AllowAnyHeader().AllowAnyMethod()));
builder.Services.AddHealthChecks();
builder.Services.AddRateLimiter(options =>
{
    options.RejectionStatusCode = StatusCodes.Status429TooManyRequests;
    options.AddFixedWindowLimiter("public-api", limiterOptions =>
    {
        limiterOptions.PermitLimit = 120;
        limiterOptions.Window = TimeSpan.FromMinutes(1);
        limiterOptions.QueueLimit = 0;
        limiterOptions.AutoReplenishment = true;
    });
});

var app = builder.Build();

if (app.Environment.IsDevelopment() || app.Environment.IsEnvironment("Local"))
{
    await app.Services.InitializeCatalogAsync();
    await app.Services.InitializeAttemptAsync();
}

app.UseCors();
app.UseRateLimiter();
app.MapHealthChecks("/health/live");
app.MapHealthChecks("/health/ready");
app.MapGet("/version", () => Results.Ok(new { service = "api", version = "0.1.0" }));

app.MapCatalogModule();
app.MapAttemptModule();
app.MapScoringModule();
app.MapReportModule();

app.MapGet("/api/status", () => Results.Ok(new
{
    status = "modular-monolith-skeleton",
    deployment = "single-api"
})).RequireRateLimiting("public-api");

app.Run();

public partial class Program;
