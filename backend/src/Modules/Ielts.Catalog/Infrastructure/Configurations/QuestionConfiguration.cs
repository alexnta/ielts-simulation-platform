using Ielts.Catalog.Domain;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Metadata.Builders;

namespace Ielts.Catalog.Infrastructure.Configurations;

internal sealed class QuestionConfiguration : IEntityTypeConfiguration<Question>
{
    public void Configure(EntityTypeBuilder<Question> builder)
    {
        builder.ToTable("questions", table => table.HasCheckConstraint("ck_questions_number_positive", "\"Number\" > 0"));
        builder.HasKey(question => question.Id);
        builder.Property(question => question.Type).HasConversion<string>().HasMaxLength(32).IsRequired();
        builder.Property(question => question.DefinitionJson).HasColumnType("jsonb").IsRequired();
        builder.Property(question => question.AnswerKeyJson).HasColumnType("jsonb").IsRequired();
        builder.HasIndex(question => new { question.QuestionGroupId, question.Number }).IsUnique();
        builder.HasIndex(question => new { question.QuestionGroupId, question.DisplayOrder }).IsUnique();
        builder.HasOne(question => question.QuestionGroup)
            .WithMany(group => group.Questions)
            .HasForeignKey(question => question.QuestionGroupId)
            .OnDelete(DeleteBehavior.Cascade);
    }
}
