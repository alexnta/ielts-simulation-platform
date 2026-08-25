using Microsoft.EntityFrameworkCore.Migrations;
using Ielts.Attempt.Domain;
using Microsoft.EntityFrameworkCore;
using AttemptEntity = Ielts.Attempt.Domain.Attempt;

#nullable disable

namespace Ielts.Attempt.Infrastructure.Migrations;

[Migration("20260825120000_InitialAttempt")]
public partial class InitialAttempt : Migration
{
    protected override void BuildTargetModel(ModelBuilder modelBuilder)
    {
        modelBuilder
            .HasDefaultSchema("attempt")
            .HasAnnotation("Npgsql:PostgresVersion", new Version(17, 0))
            .HasAnnotation("ProductVersion", "10.0.0");

        modelBuilder.Entity<AttemptEntity>(entity =>
        {
            entity.ToTable("attempts", "attempt", table => table.HasCheckConstraint("ck_attempts_status", "\"Status\" IN ('Created', 'InProgress', 'Submitted', 'Expired')"));
            entity.HasKey(attempt => attempt.Id);
            entity.Property(attempt => attempt.CandidateName).HasMaxLength(200);
            entity.Property(attempt => attempt.ContentHash).HasMaxLength(128).IsRequired();
            entity.Property(attempt => attempt.SnapshotJson).HasColumnType("jsonb").IsRequired();
            entity.Property(attempt => attempt.AnswersJson).HasColumnType("jsonb").IsRequired();
            entity.Property(attempt => attempt.Status).HasConversion<string>().HasMaxLength(32).IsRequired();
            entity.Property(attempt => attempt.CreatedAt).IsRequired();
            entity.HasIndex(attempt => attempt.Status);
        });
    }

    protected override void Up(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.EnsureSchema(name: "attempt");

        migrationBuilder.CreateTable(
            name: "attempts",
            schema: "attempt",
            columns: table => new
            {
                Id = table.Column<Guid>(type: "uuid", nullable: false),
                CandidateName = table.Column<string>(type: "character varying(200)", maxLength: 200, nullable: true),
                ExamId = table.Column<Guid>(type: "uuid", nullable: false),
                ExamVersionId = table.Column<Guid>(type: "uuid", nullable: false),
                ContentHash = table.Column<string>(type: "character varying(128)", maxLength: 128, nullable: false),
                SnapshotJson = table.Column<string>(type: "jsonb", nullable: false),
                Status = table.Column<string>(type: "character varying(32)", maxLength: 32, nullable: false),
                AnswersJson = table.Column<string>(type: "jsonb", nullable: false),
                LastAcceptedSequence = table.Column<long>(type: "bigint", nullable: false),
                CreatedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                StartedAtUtc = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: true),
                TargetEndAtUtc = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: true),
                SubmittedAtUtc = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: true)
            },
            constraints: table =>
            {
                table.PrimaryKey("PK_attempts", x => x.Id);
                table.CheckConstraint("ck_attempts_status", "\"Status\" IN ('Created', 'InProgress', 'Submitted', 'Expired')");
            });

        migrationBuilder.CreateIndex(
            name: "IX_attempts_Status",
            schema: "attempt",
            table: "attempts",
            column: "Status");
    }

    protected override void Down(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.DropTable(name: "attempts", schema: "attempt");
    }
}
