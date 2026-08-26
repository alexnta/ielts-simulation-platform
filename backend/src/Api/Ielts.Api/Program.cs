using System.Text;
using System.Threading.RateLimiting;
using Ielts.Admin;
using Ielts.Admin.Infrastructure;
using Ielts.Api;
using Ielts.Attempt;
using Ielts.BuildingBlocks.Contracts;
using Ielts.Catalog;
using Ielts.Report;
using Ielts.Scoring;
using Microsoft.AspNetCore.Authentication.JwtBearer;
using Microsoft.AspNetCore.RateLimiting;
using Microsoft.IdentityModel.Tokens;

var builder = WebApplication.CreateBuilder(args);
builder.AddPlatformObservability();

var adminJwt = builder.Configuration.GetSection(AdminJwtOptions.SectionName).Get<AdminJwtOptions>() ?? new AdminJwtOptions();
builder.Services
    .AddAuthentication(JwtBearerDefaults.AuthenticationScheme)
    .AddJwtBearer(options =>
    {
        options.MapInboundClaims = false;
        options.TokenValidationParameters = new TokenValidationParameters
        {
            ValidateIssuer = true,
            ValidIssuer = adminJwt.Issuer,
            ValidateAudience = true,
            ValidAudience = adminJwt.Audience,
            ValidateLifetime = true,
            ValidateIssuerSigningKey = true,
            IssuerSigningKey = string.IsNullOrEmpty(adminJwt.SecretKey)
                ? null
                : new SymmetricSecurityKey(Encoding.UTF8.GetBytes(adminJwt.SecretKey)),
            ClockSkew = TimeSpan.FromSeconds(30)
        };
        options.Events = new JwtBearerEvents
        {
            OnTokenValidated = AdminTokenRevocationEvents.ValidateAsync
        };
    });
builder.Services.AddAuthorization(options =>
{
    options.AddPolicy(AdminPolicies.AdminPolicy, policy => policy.RequireClaim("role", AdminPolicies.Admin));
    options.AddPolicy(AdminPolicies.CatalogEditorPolicy, policy => policy.RequireClaim("role", AdminPolicies.Admin, AdminPolicies.Editor));
});

builder.Services.AddAdminModule(builder.Configuration);
builder.Services.AddCatalogModule(builder.Configuration);
builder.Services.AddAttemptModule(builder.Configuration);
builder.Services.AddScoringModule(builder.Configuration);
builder.Services.AddReportModule(builder.Configuration);
builder.Services.AddCors(options => options.AddDefaultPolicy(policy =>
    policy.AllowAnyOrigin().AllowAnyHeader().AllowAnyMethod()));
builder.Services.AddHealthChecks();
builder.Services.AddRateLimiter(options =>
{
    options.RejectionStatusCode = StatusCodes.Status429TooManyRequests;
    options.AddFixedWindowLimiter("public-api", limiterOptions =>
    {
        limiterOptions.PermitLimit = builder.Configuration.GetValue("RateLimiting:PublicApiPermitLimit", 120);
        limiterOptions.Window = TimeSpan.FromMinutes(1);
        limiterOptions.QueueLimit = 0;
        limiterOptions.AutoReplenishment = true;
    });
    options.AddFixedWindowLimiter("admin-login", limiterOptions =>
    {
        limiterOptions.PermitLimit = builder.Configuration.GetValue("RateLimiting:AdminLoginPermitLimit", 10);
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
    await app.Services.InitializeAdminAsync();
    await app.Services.InitializeScoringAsync();
    await app.Services.InitializeReportAsync();
}

app.UseCors();
app.UseCorrelationId();
app.UseAuthentication();
app.UseAuthorization();
app.UseRateLimiter();
app.MapHealthChecks("/health/live");
app.MapHealthChecks("/health/ready");
app.MapGet("/version", () => Results.Ok(new { service = "api", version = "0.1.0" }));

app.MapAdminModule();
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
