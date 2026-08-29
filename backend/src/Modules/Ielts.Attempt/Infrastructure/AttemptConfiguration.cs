using Ielts.Attempt.Domain;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Metadata.Builders;
using AttemptEntity = Ielts.Attempt.Domain.Attempt;

namespace Ielts.Attempt.Infrastructure;

internal sealed class AttemptConfiguration : IEntityTypeConfiguration<AttemptEntity>
{
    public void Configure(EntityTypeBuilder<AttemptEntity> builder)
    {
        builder.ToTable("attempts", table => table.HasCheckConstraint("ck_attempts_status", "\"Status\" IN ('Created', 'InProgress', 'Submitted', 'Expired')"));
        builder.HasKey(attempt => attempt.Id);
        builder.Property(attempt => attempt.CandidateName).HasMaxLength(200);
        builder.Property(attempt => attempt.ContentHash).HasMaxLength(128).IsRequired();
        builder.Property(attempt => attempt.SectionType).HasMaxLength(32).IsRequired();
        builder.Property(attempt => attempt.SnapshotJson).HasColumnType("jsonb").IsRequired();
        builder.Property(attempt => attempt.AnswersJson).HasColumnType("jsonb").IsRequired();
        builder.Property(attempt => attempt.ReviewFlagsJson).HasColumnType("jsonb").IsRequired();
        builder.Property(attempt => attempt.ClientSequencesJson).HasColumnType("jsonb").IsRequired();
        builder.Property(attempt => attempt.SubmitIdempotencyKey).HasMaxLength(128);
        builder.Property(attempt => attempt.SubmissionJson).HasColumnType("jsonb");
        builder.Property(attempt => attempt.Status).HasConversion<string>().HasMaxLength(32).IsRequired();
        builder.Property(attempt => attempt.CreatedAt).IsRequired();
        builder.HasIndex(attempt => attempt.Status);
        builder.HasIndex(attempt => attempt.TestSessionId);
    }
}

internal sealed class TestSessionConfiguration : IEntityTypeConfiguration<TestSession>
{
    public void Configure(EntityTypeBuilder<TestSession> builder)
    {
        builder.ToTable("test_sessions");
        builder.HasKey(session => session.Id);
        builder.Property(session => session.CandidateName).HasMaxLength(200);
        builder.Property(session => session.SectionOrderJson).HasColumnType("jsonb").IsRequired();
        builder.Property(session => session.AttemptIdsJson).HasColumnType("jsonb").IsRequired();
        builder.Property(session => session.Status).HasConversion<string>().HasMaxLength(32).IsRequired();
        builder.Ignore(session => session.SectionOrder);
        builder.Ignore(session => session.AttemptIds);
        builder.Ignore(session => session.CurrentSection);
        builder.HasIndex(session => session.Status);
    }
}

internal sealed class AttemptOutboxMessageConfiguration : IEntityTypeConfiguration<AttemptOutboxMessage>
{
    public void Configure(EntityTypeBuilder<AttemptOutboxMessage> builder)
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
