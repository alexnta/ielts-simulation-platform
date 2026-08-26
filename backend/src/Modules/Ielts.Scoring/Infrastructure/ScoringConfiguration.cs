using Ielts.Scoring.Domain;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Metadata.Builders;

namespace Ielts.Scoring.Infrastructure;

internal sealed class GradedAttemptConfiguration : IEntityTypeConfiguration<GradedAttempt>
{
    public void Configure(EntityTypeBuilder<GradedAttempt> builder)
    {
        builder.ToTable("graded_attempts");
        builder.HasKey(graded => graded.Id);
        builder.Property(graded => graded.SectionType).HasMaxLength(32).IsRequired();
        builder.Property(graded => graded.ContentHash).HasMaxLength(128).IsRequired();
        builder.Property(graded => graded.Band).HasColumnType("numeric(3,1)");
        builder.Property(graded => graded.ResultJson).HasColumnType("jsonb").IsRequired();
        builder.HasIndex(graded => graded.ExamVersionId);
    }
}

internal sealed class ScoringInboxMessageConfiguration : IEntityTypeConfiguration<ScoringInboxMessage>
{
    public void Configure(EntityTypeBuilder<ScoringInboxMessage> builder)
    {
        builder.ToTable("inbox_messages");
        builder.HasKey(message => message.EventId);
        builder.Property(message => message.EventType).HasMaxLength(200).IsRequired();
        builder.HasIndex(message => message.AggregateId);
    }
}

internal sealed class ScoringOutboxMessageConfiguration : IEntityTypeConfiguration<ScoringOutboxMessage>
{
    public void Configure(EntityTypeBuilder<ScoringOutboxMessage> builder)
    {
        builder.ToTable("outbox_messages");
        builder.HasKey(message => message.Id);
        builder.Property(message => message.EventType).HasMaxLength(200).IsRequired();
        builder.Property(message => message.PayloadJson).HasColumnType("jsonb").IsRequired();
        builder.Property(message => message.CorrelationId).HasMaxLength(64);
        builder.Property(message => message.CausationId).HasMaxLength(64);
        builder.Property(message => message.LastError).HasMaxLength(2000);
        builder.HasIndex(message => message.ProcessedAtUtc);
        builder.HasIndex(message => new { message.AggregateId, message.EventType }).IsUnique();
    }
}
