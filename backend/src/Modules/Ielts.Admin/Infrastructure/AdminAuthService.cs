using Ielts.Admin.Domain;
using Microsoft.EntityFrameworkCore;

namespace Ielts.Admin.Infrastructure;

public sealed record AdminLoginResult(bool Success, string? Token, DateTimeOffset? ExpiresAtUtc, string? Error = null)
{
    public static AdminLoginResult InvalidCredentials { get; } = new(false, null, null, "Invalid email or password.");
}

public sealed class AdminAuthService(AdminDbContext dbContext, AdminTokenService tokenService)
{
    public async Task<AdminLoginResult> LoginAsync(string email, string password, CancellationToken cancellationToken)
    {
        ArgumentException.ThrowIfNullOrEmpty(email);
        ArgumentException.ThrowIfNullOrEmpty(password);

        var normalizedEmail = email.Trim().ToUpperInvariant();
        var user = await dbContext.Users.SingleOrDefaultAsync(user => user.Email == normalizedEmail, cancellationToken);
        if (user is null || !user.IsActive || !AdminPasswordHasher.Verify(user.PasswordHash, password))
        {
            return AdminLoginResult.InvalidCredentials;
        }

        user.RecordLogin(DateTimeOffset.UtcNow);
        await dbContext.SaveChangesAsync(cancellationToken);

        var (token, expiresAt) = tokenService.IssueToken(user);
        return new AdminLoginResult(true, token, expiresAt);
    }

    public async Task<AdminLoginResult> ChangeOwnPasswordAsync(
        Guid userId,
        string currentPassword,
        string newPassword,
        CancellationToken cancellationToken)
    {
        ArgumentException.ThrowIfNullOrEmpty(currentPassword);
        ArgumentException.ThrowIfNullOrEmpty(newPassword);

        var user = await dbContext.Users.FindAsync([userId], cancellationToken);
        if (user is null || !user.IsActive || !AdminPasswordHasher.Verify(user.PasswordHash, currentPassword))
        {
            return AdminLoginResult.InvalidCredentials;
        }

        user.ChangePassword(AdminPasswordHasher.Hash(newPassword));
        await dbContext.SaveChangesAsync(cancellationToken);
        return new AdminLoginResult(true, null, null);
    }
}
