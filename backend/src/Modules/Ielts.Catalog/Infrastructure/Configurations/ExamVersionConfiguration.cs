using Ielts.Catalog.Domain;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Metadata.Builders;

namespace Ielts.Catalog.Infrastructure.Configurations;

internal sealed class ExamVersionConfiguration : IEntityTypeConfiguration<ExamVersion>
{
    public void Configure(EntityTypeBuilder<ExamVersion> builder)
    {
        builder.ToTable("exam_versions", table => table.HasCheckConstraint("ck_exam_versions_version_number_positive", "\"VersionNumber\" > 0"));
        builder.HasKey(version => version.Id);
        builder.Property(version => version.Status).HasConversion<string>().HasMaxLength(32).IsRequired();
        builder.Property(version => version.ContentHash).HasMaxLength(128).IsRequired();
        builder.Property(version => version.CreatedAt).IsRequired();
        builder.HasIndex(version => new { version.ExamId, version.VersionNumber }).IsUnique();
        builder.HasOne(version => version.Exam)
            .WithMany(exam => exam.Versions)
            .HasForeignKey(version => version.ExamId)
            .OnDelete(DeleteBehavior.Restrict);
    }
}
