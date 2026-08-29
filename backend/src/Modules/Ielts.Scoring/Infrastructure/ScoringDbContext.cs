using Ielts.Scoring.Domain;
using Microsoft.EntityFrameworkCore;

namespace Ielts.Scoring.Infrastructure;

public sealed class ScoringDbContext(DbContextOptions<ScoringDbContext> options) : DbContext(options)
{
    public DbSet<GradedAttempt> GradedAttempts => Set<GradedAttempt>();

    public DbSet<WritingSubmission> WritingSubmissions => Set<WritingSubmission>();

    public DbSet<ScoringInboxMessage> InboxMessages => Set<ScoringInboxMessage>();

    public DbSet<ScoringOutboxMessage> OutboxMessages => Set<ScoringOutboxMessage>();

    protected override void OnModelCreating(ModelBuilder modelBuilder)
    {
        modelBuilder.HasDefaultSchema("scoring");
        modelBuilder.ApplyConfigurationsFromAssembly(typeof(ScoringDbContext).Assembly);
    }
}
