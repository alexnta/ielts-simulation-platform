using Ielts.Catalog.Domain;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Metadata.Builders;

namespace Ielts.Catalog.Infrastructure.Configurations;

internal sealed class ExamConfiguration : IEntityTypeConfiguration<Exam>
{
    public void Configure(EntityTypeBuilder<Exam> builder)
    {
        builder.ToTable("exams");
        builder.HasKey(exam => exam.Id);
        builder.Property(exam => exam.Code).HasMaxLength(100).IsRequired();
        builder.Property(exam => exam.Name).HasMaxLength(200).IsRequired();
        builder.Property(exam => exam.Type).HasConversion<string>().HasMaxLength(32).IsRequired();
        builder.HasIndex(exam => exam.Code).IsUnique();
    }
}
