using Ielts.Catalog.Domain;
using Microsoft.EntityFrameworkCore;

namespace Ielts.Catalog.Infrastructure;

public sealed class CatalogDbContext(DbContextOptions<CatalogDbContext> options) : DbContext(options)
{
    public DbSet<Exam> Exams => Set<Exam>();

    public DbSet<ExamVersion> ExamVersions => Set<ExamVersion>();

    public DbSet<Section> Sections => Set<Section>();

    public DbSet<Part> Parts => Set<Part>();

    public DbSet<QuestionGroup> QuestionGroups => Set<QuestionGroup>();

    public DbSet<Question> Questions => Set<Question>();

    protected override void OnModelCreating(ModelBuilder modelBuilder)
    {
        modelBuilder.HasDefaultSchema("catalog");
        modelBuilder.ApplyConfigurationsFromAssembly(typeof(CatalogDbContext).Assembly);
    }
}
