using Ielts.Catalog.Domain;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Metadata.Builders;

namespace Ielts.Catalog.Infrastructure.Configurations;

internal sealed class QuestionGroupConfiguration : IEntityTypeConfiguration<QuestionGroup>
{
    public void Configure(EntityTypeBuilder<QuestionGroup> builder)
    {
        builder.ToTable("question_groups");
        builder.HasKey(group => group.Id);
        builder.Property(group => group.Title).HasMaxLength(200).IsRequired();
        builder.Property(group => group.Instructions).HasMaxLength(2000).IsRequired();
        builder.Property(group => group.ContentJson).HasColumnType("jsonb").IsRequired();
        builder.HasOne(group => group.Part)
            .WithMany(part => part.QuestionGroups)
            .HasForeignKey(group => group.PartId)
            .OnDelete(DeleteBehavior.Cascade);
    }
}
