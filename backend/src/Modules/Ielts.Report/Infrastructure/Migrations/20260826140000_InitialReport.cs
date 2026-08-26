using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Infrastructure;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Ielts.Report.Infrastructure.Migrations;

[DbContext(typeof(ReportDbContext))]
[Migration("20260826140000_InitialReport")]
public sealed class InitialReport : Migration
{
    protected override void Up(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.EnsureSchema(name: "report");

        migrationBuilder.CreateTable(
            name: "attempt_reports",
            schema: "report",
            columns: table => new
            {
                Id = table.Column<Guid>(type: "uuid", nullable: false),
                ExamId = table.Column<Guid>(type: "uuid", nullable: false),
                ExamVersionId = table.Column<Guid>(type: "uuid", nullable: false),
                SectionType = table.Column<string>(type: "character varying(32)", maxLength: 32, nullable: false),
                ContentHash = table.Column<string>(type: "character varying(128)", maxLength: 128, nullable: false),
                CorrectCount = table.Column<int>(type: "integer", nullable: false),
                ObjectiveQuestionCount = table.Column<int>(type: "integer", nullable: false),
                AnsweredCount = table.Column<int>(type: "integer", nullable: false),
                Band = table.Column<decimal>(type: "numeric(3,1)", nullable: true),
                BandConversionVersion = table.Column<int>(type: "integer", nullable: false),
                IsBandProvisional = table.Column<bool>(type: "boolean", nullable: false),
                GradedAtUtc = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                ResultJson = table.Column<string>(type: "jsonb", nullable: false)
            },
            constraints: table => table.PrimaryKey("PK_attempt_reports", item => item.Id));

        migrationBuilder.CreateTable(
            name: "pdf_jobs",
            schema: "report",
            columns: table => new
            {
                Id = table.Column<Guid>(type: "uuid", nullable: false),
                AttemptId = table.Column<Guid>(type: "uuid", nullable: false),
                Status = table.Column<int>(type: "integer", nullable: false),
                CreatedAtUtc = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                StartedAtUtc = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: true),
                CompletedAtUtc = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: true),
                Error = table.Column<string>(type: "character varying(2000)", maxLength: 2000, nullable: true),
                Pdf = table.Column<byte[]>(type: "bytea", nullable: true)
            },
            constraints: table => table.PrimaryKey("PK_pdf_jobs", item => item.Id));

        migrationBuilder.CreateIndex(
            name: "IX_attempt_reports_ExamVersionId",
            schema: "report",
            table: "attempt_reports",
            column: "ExamVersionId");

        migrationBuilder.CreateIndex(
            name: "IX_pdf_jobs_AttemptId",
            schema: "report",
            table: "pdf_jobs",
            column: "AttemptId");

        migrationBuilder.CreateIndex(
            name: "IX_pdf_jobs_Status",
            schema: "report",
            table: "pdf_jobs",
            column: "Status");
    }

    protected override void Down(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.DropTable(name: "attempt_reports", schema: "report");
        migrationBuilder.DropTable(name: "pdf_jobs", schema: "report");
    }
}
