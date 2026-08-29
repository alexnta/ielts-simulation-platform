using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Infrastructure;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Ielts.Scoring.Infrastructure.Migrations;

[DbContext(typeof(ScoringDbContext))]
[Migration("20260829120000_AddWritingMarking")]
public sealed class AddWritingMarking : Migration
{
    private static readonly string[] AttemptQuestionColumns = ["AttemptId", "QuestionId"];

    protected override void Up(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.CreateTable(
            name: "writing_submissions",
            schema: "scoring",
            columns: table => new
            {
                Id = table.Column<Guid>(type: "uuid", nullable: false),
                AttemptId = table.Column<Guid>(type: "uuid", nullable: false),
                ExamId = table.Column<Guid>(type: "uuid", nullable: false),
                ExamVersionId = table.Column<Guid>(type: "uuid", nullable: false),
                QuestionId = table.Column<Guid>(type: "uuid", nullable: false),
                TaskNumber = table.Column<int>(type: "integer", nullable: false),
                EssayText = table.Column<string>(type: "text", nullable: false),
                WordCount = table.Column<int>(type: "integer", nullable: false),
                SubmittedAtUtc = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                Status = table.Column<string>(type: "character varying(32)", maxLength: 32, nullable: false),
                Mode = table.Column<string>(type: "character varying(32)", maxLength: 32, nullable: true),
                TaskAchievement = table.Column<decimal>(type: "numeric(3,1)", nullable: true),
                CoherenceCohesion = table.Column<decimal>(type: "numeric(3,1)", nullable: true),
                LexicalResource = table.Column<decimal>(type: "numeric(3,1)", nullable: true),
                GrammaticalRange = table.Column<decimal>(type: "numeric(3,1)", nullable: true),
                OverallBand = table.Column<decimal>(type: "numeric(3,1)", nullable: true),
                Feedback = table.Column<string>(type: "character varying(4000)", maxLength: 4000, nullable: true),
                MarkedBy = table.Column<string>(type: "character varying(256)", maxLength: 256, nullable: true),
                MarkedAtUtc = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: true)
            },
            constraints: table => table.PrimaryKey("PK_writing_submissions", item => item.Id));

        // One row per task per attempt keeps redelivery of the submitted event idempotent.
        migrationBuilder.CreateIndex(
            name: "IX_writing_submissions_AttemptId_QuestionId",
            schema: "scoring",
            table: "writing_submissions",
            columns: AttemptQuestionColumns,
            unique: true);

        migrationBuilder.CreateIndex(
            name: "IX_writing_submissions_Status_SubmittedAtUtc",
            schema: "scoring",
            table: "writing_submissions",
            columns: ["Status", "SubmittedAtUtc"]);
    }

    protected override void Down(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.DropTable(name: "writing_submissions", schema: "scoring");
    }
}
