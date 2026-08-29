using Ielts.Report.Domain;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Metadata.Builders;

namespace Ielts.Report.Infrastructure;

public sealed class ReportDbContext(DbContextOptions<ReportDbContext> options) : DbContext(options)
{
    public DbSet<AttemptReport> AttemptReports => Set<AttemptReport>();

    public DbSet<ReportPdfJob> PdfJobs => Set<ReportPdfJob>();

    protected override void OnModelCreating(ModelBuilder modelBuilder)
    {
        modelBuilder.HasDefaultSchema("report");
        modelBuilder.ApplyConfigurationsFromAssembly(typeof(ReportDbContext).Assembly);
    }
}

internal sealed class AttemptReportConfiguration : IEntityTypeConfiguration<AttemptReport>
{
    public void Configure(EntityTypeBuilder<AttemptReport> builder)
    {
        builder.ToTable("attempt_reports");
        builder.HasKey(report => report.Id);
        builder.Property(report => report.SectionType).HasMaxLength(32).IsRequired();
        builder.Property(report => report.ContentHash).HasMaxLength(128).IsRequired();
        builder.Property(report => report.Band).HasColumnType("numeric(3,1)");
        builder.Property(report => report.ResultJson).HasColumnType("jsonb").IsRequired();
        builder.Property(report => report.WritingMarkJson).HasColumnType("jsonb");
        builder.HasIndex(report => report.ExamVersionId);
    }
}

internal sealed class ReportPdfJobConfiguration : IEntityTypeConfiguration<ReportPdfJob>
{
    public void Configure(EntityTypeBuilder<ReportPdfJob> builder)
    {
        builder.ToTable("pdf_jobs");
        builder.HasKey(job => job.Id);
        builder.Property(job => job.Error).HasMaxLength(2000);
        builder.Property(job => job.Pdf).HasColumnType("bytea");
        builder.HasIndex(job => job.AttemptId);
        builder.HasIndex(job => job.Status);
    }
}
