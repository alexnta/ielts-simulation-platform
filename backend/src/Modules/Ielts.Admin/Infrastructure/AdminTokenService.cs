using System.Text;
using Ielts.Admin.Domain;
using Ielts.BuildingBlocks.Contracts;
using Microsoft.Extensions.Options;
using Microsoft.IdentityModel.JsonWebTokens;
using Microsoft.IdentityModel.Tokens;

namespace Ielts.Admin.Infrastructure;

public sealed class AdminTokenService(IOptions<AdminJwtOptions> options)
{
    private static readonly JsonWebTokenHandler TokenHandler = new();

    public (string Token, DateTimeOffset ExpiresAtUtc) IssueToken(AdminUser user)
    {
        ArgumentNullException.ThrowIfNull(user);

        var settings = options.Value;
        if (settings.SecretKey.Length < 32)
        {
            throw new InvalidOperationException("Admin:Jwt:SecretKey must be configured with at least 32 characters.");
        }

        var issuedAt = DateTimeOffset.UtcNow;
        var expiresAt = issuedAt.AddMinutes(Math.Max(1, settings.LifetimeMinutes));
        var token = TokenHandler.CreateToken(new SecurityTokenDescriptor
        {
            Issuer = settings.Issuer,
            Audience = settings.Audience,
            IssuedAt = issuedAt.UtcDateTime,
            NotBefore = issuedAt.UtcDateTime,
            Expires = expiresAt.UtcDateTime,
            SigningCredentials = new SigningCredentials(
                new SymmetricSecurityKey(Encoding.UTF8.GetBytes(settings.SecretKey)),
                SecurityAlgorithms.HmacSha256),
            Claims = new Dictionary<string, object>
            {
                [JwtRegisteredClaimNames.Sub] = user.Id.ToString(),
                ["email"] = user.Email,
                ["role"] = user.Role.ToName(),
                ["tokenVersion"] = user.TokenVersion
            }
        });

        return (token, expiresAt);
    }
}
