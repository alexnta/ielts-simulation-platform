using Ielts.Admin.Domain;
using Microsoft.EntityFrameworkCore;

namespace Ielts.Admin.Infrastructure;

public sealed record AdminUserSummary(
    Guid Id,
    string Email,
    string Role,
    bool IsActive,
    DateTimeOffset CreatedAt,
    DateTimeOffset? LastLoginAt);

public sealed record AdminUserResult(string Outcome, string? Error, AdminUserSummary? User = null);

public sealed class AdminUserManagementService(AdminDbContext dbContext)
{
    public async Task<IReadOnlyList<AdminUserSummary>> GetAllAsync(CancellationToken cancellationToken)
    {
        var users = await dbContext.Users
            .AsNoTracking()
            .OrderBy(user => user.Email)
            .ToListAsync(cancellationToken);
        return users.Select(ToSummary).ToList();
    }

    public async Task<AdminUserResult> CreateAsync(string email, string password, AdminRole role, CancellationToken cancellationToken)
    {
        var normalizedEmail = email.Trim().ToUpperInvariant();
        if (await dbContext.Users.AnyAsync(user => user.Email == normalizedEmail, cancellationToken))
        {
            return new AdminUserResult("Duplicate", $"An account with email '{email.Trim()}' already exists.");
        }

        var user = new AdminUser(Guid.NewGuid(), normalizedEmail, AdminPasswordHasher.Hash(password), role);
        dbContext.Users.Add(user);
        await dbContext.SaveChangesAsync(cancellationToken);
        return new AdminUserResult("Created", null, ToSummary(user));
    }

    public async Task<AdminUserResult> SetPasswordAsync(Guid userId, string newPassword, CancellationToken cancellationToken)
    {
        var user = await dbContext.Users.FindAsync([userId], cancellationToken);
        if (user is null)
        {
            return new AdminUserResult("NotFound", "Admin user not found.");
        }

        user.ChangePassword(AdminPasswordHasher.Hash(newPassword));
        await dbContext.SaveChangesAsync(cancellationToken);
        return new AdminUserResult("Updated", null, ToSummary(user));
    }

    public async Task<AdminUserResult> SetStatusAsync(Guid userId, bool isActive, Guid actorUserId, CancellationToken cancellationToken)
    {
        if (!isActive && userId == actorUserId)
        {
            return new AdminUserResult("Rejected", "You cannot deactivate your own account.");
        }

        var user = await dbContext.Users.FindAsync([userId], cancellationToken);
        if (user is null)
        {
            return new AdminUserResult("NotFound", "Admin user not found.");
        }

        if (!isActive && user.Role == AdminRole.Admin)
        {
            var activeAdmins = await dbContext.Users.CountAsync(
                candidate => candidate.Role == AdminRole.Admin && candidate.IsActive,
                cancellationToken);
            if (activeAdmins <= 1)
            {
                return new AdminUserResult("Rejected", "At least one active administrator is required.");
            }
        }

        if (isActive == user.IsActive)
        {
            return new AdminUserResult("Duplicate", $"The account is already {(isActive ? "active" : "inactive")}.");
        }

        if (isActive)
        {
            user.Activate();
        }
        else
        {
            user.Deactivate();
        }

        await dbContext.SaveChangesAsync(cancellationToken);
        return new AdminUserResult("Updated", null, ToSummary(user));
    }

    private static AdminUserSummary ToSummary(AdminUser user) => new(
        user.Id,
        user.Email,
        user.Role.ToName(),
        user.IsActive,
        user.CreatedAt,
        user.LastLoginAt);
}
