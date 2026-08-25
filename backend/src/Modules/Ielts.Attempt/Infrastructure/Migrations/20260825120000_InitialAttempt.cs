using Microsoft.EntityFrameworkCore.Migrations;
using Ielts.Attempt.Domain;
using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Infrastructure;
using AttemptEntity = Ielts.Attempt.Domain.Attempt;

#nullable disable

namespace Ielts.Attempt.Infrastructure.Migrations;

[DbContext(typeof(AttemptDbContext))]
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

        migrationBuilder.Sql(
            """
            CREATE TABLE IF NOT EXISTS attempt.attempts (
                "Id" uuid NOT NULL,
                "CandidateName" character varying(200),
                "ExamId" uuid NOT NULL,
                "ExamVersionId" uuid NOT NULL,
                "ContentHash" character varying(128) NOT NULL,
                "SnapshotJson" jsonb NOT NULL,
                "Status" character varying(32) NOT NULL,
                "AnswersJson" jsonb NOT NULL,
                "LastAcceptedSequence" bigint NOT NULL,
                "CreatedAt" timestamp with time zone NOT NULL,
                "StartedAtUtc" timestamp with time zone,
                "TargetEndAtUtc" timestamp with time zone,
                "SubmittedAtUtc" timestamp with time zone,
                CONSTRAINT "PK_attempts" PRIMARY KEY ("Id"),
                CONSTRAINT ck_attempts_status CHECK ("Status" IN ('Created', 'InProgress', 'Submitted', 'Expired'))
            );

            CREATE INDEX IF NOT EXISTS "IX_attempts_Status"
                ON attempt.attempts ("Status");
            """);
    }

    protected override void Down(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.DropTable(name: "attempts", schema: "attempt");
    }
}
