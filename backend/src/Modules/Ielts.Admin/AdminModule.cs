using System.Security.Claims;
using System.Threading.RateLimiting;
using Ielts.Admin.Domain;
using Ielts.Admin.Infrastructure;
using Microsoft.AspNetCore.Builder;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Routing;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.EntityFrameworkCore;
using Microsoft.IdentityModel.JsonWebTokens;

namespace Ielts.Admin;

public static class AdminModule
{
    public static IServiceCollection AddAdminModule(this IServiceCollection services, IConfiguration configuration)
    {
        var connectionString = configuration.GetConnectionString("Ielts")
            ?? throw new InvalidOperationException("ConnectionStrings:Ielts is required.");

        services.AddDbContext<AdminDbContext>(options => options.UseNpgsql(connectionString));
        services.AddOptions<AdminJwtOptions>().Bind(configuration.GetSection(AdminJwtOptions.SectionName));
        services.AddScoped<AdminTokenService>();
        services.AddScoped<AdminAuthService>();
        services.AddScoped<AdminUserManagementService>();
        services.AddScoped<AdminTokenRevocationValidator>();
        return services;
    }

    public static async Task InitializeAdminAsync(this IServiceProvider services, CancellationToken cancellationToken = default)
    {
        await using var scope = services.CreateAsyncScope();
        var dbContext = scope.ServiceProvider.GetRequiredService<AdminDbContext>();
        await dbContext.Database.MigrateAsync(cancellationToken);
        var configuration = scope.ServiceProvider.GetRequiredService<IConfiguration>();
        await AdminSeedData.SeedAsync(dbContext, configuration, cancellationToken);
    }

    public static IEndpointRouteBuilder MapAdminModule(this IEndpointRouteBuilder endpoints)
    {
        endpoints.MapPost("/api/admin/auth/login", async (
                LoginRequest request,
                AdminAuthService authService,
                CancellationToken cancellationToken) =>
            {
                if (string.IsNullOrWhiteSpace(request.Email) || string.IsNullOrWhiteSpace(request.Password))
                {
                    return Results.BadRequest(new { error = "Email and password are required." });
                }

                var result = await authService.LoginAsync(request.Email, request.Password, cancellationToken);
                return result.Success
                    ? Results.Ok(new { token = result.Token, expiresAtUtc = result.ExpiresAtUtc })
                    : Results.Json(new { error = result.Error }, statusCode: StatusCodes.Status401Unauthorized);
            })
            .AllowAnonymous()
            .RequireRateLimiting("admin-login");

        endpoints.MapPut("/api/admin/auth/password", async (
                ChangeOwnPasswordRequest request,
                ClaimsPrincipal principal,
                AdminAuthService authService,
                CancellationToken cancellationToken) =>
            {
                if (!Guid.TryParse(principal.FindFirst(JwtRegisteredClaimNames.Sub)?.Value, out var userId))
                {
                    return Results.Unauthorized();
                }

                var passwordError = ValidatePassword(request.NewPassword);
                if (passwordError is not null)
                {
                    return Results.BadRequest(new { error = passwordError });
                }

                var result = await authService.ChangeOwnPasswordAsync(userId, request.CurrentPassword, request.NewPassword, cancellationToken);
                return result.Success
                    ? Results.Ok(new { outcome = "Updated" })
                    : Results.Json(new { error = result.Error }, statusCode: StatusCodes.Status401Unauthorized);
            })
            .RequireAuthorization(Ielts.BuildingBlocks.Contracts.AdminPolicies.CatalogEditorPolicy)
            .RequireRateLimiting("public-api");

        MapAdminUserEndpoints(endpoints);

        return endpoints;
    }

    private static void MapAdminUserEndpoints(IEndpointRouteBuilder endpoints)
    {
        endpoints.MapGet("/api/admin/users", async (
                AdminUserManagementService users,
                CancellationToken cancellationToken) =>
            {
                var result = await users.GetAllAsync(cancellationToken);
                return Results.Ok(new { users = result });
            })
            .RequireAuthorization(Ielts.BuildingBlocks.Contracts.AdminPolicies.AdminPolicy)
            .RequireRateLimiting("public-api");

        endpoints.MapPost("/api/admin/users", async (
                CreateUserRequest request,
                AdminUserManagementService users,
                CancellationToken cancellationToken) =>
            {
                var emailError = ValidateEmail(request.Email);
                if (emailError is not null)
                {
                    return Results.BadRequest(new { error = emailError });
                }

                var passwordError = ValidatePassword(request.Password);
                if (passwordError is not null)
                {
                    return Results.BadRequest(new { error = passwordError });
                }

                if (!AdminRoleNames.TryParse(request.Role, out var role))
                {
                    return Results.BadRequest(new { error = "Role must be 'Admin' or 'Editor'." });
                }

                var result = await users.CreateAsync(request.Email, request.Password, role, cancellationToken);
                return result.Outcome switch
                {
                    "Created" => Results.Created($"/api/admin/users/{result.User!.Id}", new { user = result.User }),
                    "Duplicate" => Results.Json(new { error = result.Error }, statusCode: StatusCodes.Status409Conflict),
                    _ => Results.BadRequest(new { error = result.Error })
                };
            })
            .RequireAuthorization(Ielts.BuildingBlocks.Contracts.AdminPolicies.AdminPolicy)
            .RequireRateLimiting("public-api");

        endpoints.MapPut("/api/admin/users/{userId:guid}/password", async (
                Guid userId,
                ResetPasswordRequest request,
                AdminUserManagementService users,
                CancellationToken cancellationToken) =>
            {
                var passwordError = ValidatePassword(request.NewPassword);
                if (passwordError is not null)
                {
                    return Results.BadRequest(new { error = passwordError });
                }

                var result = await users.SetPasswordAsync(userId, request.NewPassword, cancellationToken);
                return result.Outcome switch
                {
                    "Updated" => Results.Ok(new { outcome = result.Outcome, user = result.User }),
                    "NotFound" => Results.NotFound(new { error = result.Error }),
                    _ => Results.BadRequest(new { error = result.Error })
                };
            })
            .RequireAuthorization(Ielts.BuildingBlocks.Contracts.AdminPolicies.AdminPolicy)
            .RequireRateLimiting("public-api");

        endpoints.MapPut("/api/admin/users/{userId:guid}/status", async (
                Guid userId,
                SetStatusRequest request,
                ClaimsPrincipal principal,
                AdminUserManagementService users,
                CancellationToken cancellationToken) =>
            {
                if (!Guid.TryParse(principal.FindFirst(JwtRegisteredClaimNames.Sub)?.Value, out var actorUserId))
                {
                    return Results.Unauthorized();
                }

                var result = await users.SetStatusAsync(userId, request.IsActive, actorUserId, cancellationToken);
                return result.Outcome switch
                {
                    "Updated" => Results.Ok(new { outcome = result.Outcome, user = result.User }),
                    "NotFound" => Results.NotFound(new { error = result.Error }),
                    _ => Results.BadRequest(new { error = result.Error })
                };
            })
            .RequireAuthorization(Ielts.BuildingBlocks.Contracts.AdminPolicies.AdminPolicy)
            .RequireRateLimiting("public-api");
    }

    private static string? ValidateEmail(string? email)
    {
        if (string.IsNullOrWhiteSpace(email))
        {
            return "Email is required.";
        }

        var trimmed = email.Trim();
        if (trimmed.Length > 256)
        {
            return "Email must not exceed 256 characters.";
        }

        if (!trimmed.Contains('@') || trimmed.StartsWith('@') || trimmed.EndsWith('@'))
        {
            return "Email is not a valid address.";
        }

        return null;
    }

    private static string? ValidatePassword(string? password)
    {
        if (string.IsNullOrWhiteSpace(password))
        {
            return "Password is required.";
        }

        if (password.Length is < 10 or > 128)
        {
            return "Password must be between 10 and 128 characters.";
        }

        return null;
    }

    public sealed record LoginRequest(string Email, string Password);
    public sealed record ChangeOwnPasswordRequest(string CurrentPassword, string NewPassword);
    public sealed record CreateUserRequest(string Email, string Password, string Role);
    public sealed record ResetPasswordRequest(string NewPassword);
    public sealed record SetStatusRequest(bool IsActive);
}
