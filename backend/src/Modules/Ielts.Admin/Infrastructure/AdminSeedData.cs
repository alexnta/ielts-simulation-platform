using Ielts.Admin.Domain;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.Configuration;

namespace Ielts.Admin.Infrastructure;

public static class AdminSeedData
{
    public static async Task SeedAsync(AdminDbContext dbContext, IConfiguration configuration, CancellationToken cancellationToken = default)
    {
        var email = configuration["Admin:Seed:Email"];
        var password = configuration["Admin:Seed:Password"];
        if (string.IsNullOrWhiteSpace(email) || string.IsNullOrWhiteSpace(password))
        {
            return;
        }

        var normalizedEmail = email.Trim().ToUpperInvariant();
        if (await dbContext.Users.AnyAsync(user => user.Email == normalizedEmail, cancellationToken))
        {
            return;
        }

        dbContext.Users.Add(new AdminUser(Guid.NewGuid(), normalizedEmail, AdminPasswordHasher.Hash(password)));
        await dbContext.SaveChangesAsync(cancellationToken);
    }
}
