using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Infrastructure;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Ielts.Attempt.Infrastructure.Migrations;

[DbContext(typeof(AttemptDbContext))]
[Migration("20260829140000_AddTestSessions")]
public sealed class AddTestSessions : Migration
{
    protected override void Up(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.CreateTable(
            name: "test_sessions",
            schema: "attempt",
            columns: table => new
            {
                Id = table.Column<Guid>(type: "uuid", nullable: false),
                ExamId = table.Column<Guid>(type: "uuid", nullable: false),
                ExamVersionId = table.Column<Guid>(type: "uuid", nullable: false),
                CandidateName = table.Column<string>(type: "character varying(200)", maxLength: 200, nullable: true),
                SectionOrderJson = table.Column<string>(type: "jsonb", nullable: false),
                AttemptIdsJson = table.Column<string>(type: "jsonb", nullable: false),
                CurrentIndex = table.Column<int>(type: "integer", nullable: false),
                Status = table.Column<string>(type: "character varying(32)", maxLength: 32, nullable: false),
                CreatedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                CompletedAtUtc = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: true)
            },
            constraints: table => table.PrimaryKey("PK_test_sessions", item => item.Id));

        migrationBuilder.CreateIndex(
            name: "IX_test_sessions_Status",
            schema: "attempt",
            table: "test_sessions",
            column: "Status");

        // Sequencing metadata only; the attempt keeps every timer and submission guarantee.
        migrationBuilder.AddColumn<Guid>(
            name: "TestSessionId",
            schema: "attempt",
            table: "attempts",
            type: "uuid",
            nullable: true);

        migrationBuilder.CreateIndex(
            name: "IX_attempts_TestSessionId",
            schema: "attempt",
            table: "attempts",
            column: "TestSessionId");
    }

    protected override void Down(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.DropIndex(name: "IX_attempts_TestSessionId", schema: "attempt", table: "attempts");
        migrationBuilder.DropColumn(name: "TestSessionId", schema: "attempt", table: "attempts");
        migrationBuilder.DropTable(name: "test_sessions", schema: "attempt");
    }
}
