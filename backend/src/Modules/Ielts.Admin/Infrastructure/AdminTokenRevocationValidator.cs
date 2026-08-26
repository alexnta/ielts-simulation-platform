using System.Security.Claims;
using Ielts.Admin.Domain;
using Microsoft.EntityFrameworkCore;
using Microsoft.AspNetCore.Authentication.JwtBearer;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.IdentityModel.JsonWebTokens;

namespace Ielts.Admin.Infrastructure;

/// <summary>
/// Checks that the JWT subject still maps to an active admin user whose token version
/// matches the persisted one. Called from JwtBearer authentication so revoked tokens
/// fail authentication (401) instead of waiting for natural expiry.
/// </summary>
public sealed class AdminTokenRevocationValidator(AdminDbContext dbContext)
{
    public async Task<bool> IsValidAsync(Guid userId, int tokenVersion, CancellationToken cancellationToken = default)
    {
        return await dbContext.Users
            .AsNoTracking()
            .AnyAsync(user => user.Id == userId && user.IsActive && user.TokenVersion == tokenVersion, cancellationToken);
    }
}

public static class AdminTokenRevocationEvents
{
    public static async Task ValidateAsync(TokenValidatedContext context)
    {
        if (context.Principal?.Identity?.IsAuthenticated != true)
        {
            return;
        }

        var subject = context.Principal.FindFirst(JwtRegisteredClaimNames.Sub)?.Value;
        var versionClaim = context.Principal.FindFirst("tokenVersion")?.Value;
        if (!Guid.TryParse(subject, out var userId) || !int.TryParse(versionClaim, out var tokenVersion))
        {
            context.Fail("Admin token is missing identity claims.");
            return;
        }

        var validator = context.HttpContext.RequestServices.GetRequiredService<AdminTokenRevocationValidator>();
        if (!await validator.IsValidAsync(userId, tokenVersion, context.HttpContext.RequestAborted))
        {
            context.Fail("Admin account is deactivated or the token has been revoked.");
        }
    }
}
