namespace Ielts.Admin.Domain;

public sealed class AdminUser
{
    private AdminUser()
    {
    }

    public AdminUser(Guid id, string email, string passwordHash, AdminRole role = AdminRole.Admin)
    {
        Id = id;
        Email = email.Trim().ToUpperInvariant();
        PasswordHash = passwordHash;
        Role = role;
    }

    public Guid Id { get; private set; }

    public string Email { get; private set; } = string.Empty;

    public string PasswordHash { get; private set; } = string.Empty;

    public AdminRole Role { get; private set; } = AdminRole.Admin;

    public bool IsActive { get; private set; } = true;

    public int TokenVersion { get; private set; }

    public DateTimeOffset CreatedAt { get; private set; } = DateTimeOffset.UtcNow;

    public DateTimeOffset? LastLoginAt { get; private set; }

    internal void RecordLogin(DateTimeOffset loggedInAt)
    {
        LastLoginAt = loggedInAt;
    }

    /// <summary>
    /// Replaces the password hash and bumps the token version so previously issued
    /// JWTs are rejected immediately instead of waiting for expiry.
    /// </summary>
    internal void ChangePassword(string passwordHash)
    {
        PasswordHash = passwordHash;
        TokenVersion++;
    }

    internal void Deactivate()
    {
        IsActive = false;
        TokenVersion++;
    }

    internal void Activate()
    {
        IsActive = true;
        TokenVersion++;
    }
}
