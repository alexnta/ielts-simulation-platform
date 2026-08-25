using Ielts.Catalog.Domain;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Metadata.Builders;

namespace Ielts.Catalog.Infrastructure.Configurations;

internal sealed class PartConfiguration : IEntityTypeConfiguration<Part>
{
    public void Configure(EntityTypeBuilder<Part> builder)
    {
        builder.ToTable("parts", table => table.HasCheckConstraint("ck_parts_number_positive", "\"Number\" > 0"));
        builder.HasKey(part => part.Id);
        builder.Property(part => part.Title).HasMaxLength(200).IsRequired();
        builder.HasIndex(part => new { part.SectionId, part.Number }).IsUnique();
        builder.HasIndex(part => new { part.SectionId, part.DisplayOrder }).IsUnique();
        builder.HasOne(part => part.Section)
            .WithMany(section => section.Parts)
            .HasForeignKey(part => part.SectionId)
            .OnDelete(DeleteBehavior.Cascade);
    }
}
