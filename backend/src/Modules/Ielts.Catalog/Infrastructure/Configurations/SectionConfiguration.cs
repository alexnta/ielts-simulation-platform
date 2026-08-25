using Ielts.Catalog.Domain;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Metadata.Builders;

namespace Ielts.Catalog.Infrastructure.Configurations;

internal sealed class SectionConfiguration : IEntityTypeConfiguration<Section>
{
    public void Configure(EntityTypeBuilder<Section> builder)
    {
        builder.ToTable("sections", table => table.HasCheckConstraint("ck_sections_duration_positive", "\"DurationSeconds\" > 0"));
        builder.HasKey(section => section.Id);
        builder.Property(section => section.Type).HasConversion<string>().HasMaxLength(32).IsRequired();
        builder.HasIndex(section => new { section.ExamVersionId, section.Type }).IsUnique();
        builder.HasIndex(section => new { section.ExamVersionId, section.DisplayOrder }).IsUnique();
        builder.HasOne(section => section.ExamVersion)
            .WithMany(version => version.Sections)
            .HasForeignKey(section => section.ExamVersionId)
            .OnDelete(DeleteBehavior.Cascade);
    }
}
