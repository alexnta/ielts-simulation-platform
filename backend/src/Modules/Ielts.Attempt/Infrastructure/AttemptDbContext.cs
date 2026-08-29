using Ielts.Attempt.Domain;
using Microsoft.EntityFrameworkCore;
using AttemptEntity = Ielts.Attempt.Domain.Attempt;

namespace Ielts.Attempt.Infrastructure;

public sealed class AttemptDbContext(DbContextOptions<AttemptDbContext> options) : DbContext(options)
{
    public DbSet<AttemptEntity> Attempts => Set<AttemptEntity>();

    public DbSet<TestSession> TestSessions => Set<TestSession>();

    public DbSet<AttemptOutboxMessage> OutboxMessages => Set<AttemptOutboxMessage>();

    protected override void OnModelCreating(ModelBuilder modelBuilder)
    {
        modelBuilder.HasDefaultSchema("attempt");
        modelBuilder.ApplyConfigurationsFromAssembly(typeof(AttemptDbContext).Assembly);
    }
}
