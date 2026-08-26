using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Infrastructure;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Ielts.Scoring.Infrastructure.Migrations;

[DbContext(typeof(ScoringDbContext))]
[Migration("20260826130000_InitialScoring")]
public sealed class InitialScoring : Migration
{
    private static readonly string[] AggregateEventColumns = ["AggregateId", "EventType"];

    protected override void Up(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.EnsureSchema(name: "scoring");

        migrationBuilder.CreateTable(
            name: "graded_attempts",
            schema: "scoring",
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
            constraints: table => table.PrimaryKey("PK_graded_attempts", item => item.Id));

        migrationBuilder.CreateTable(
            name: "inbox_messages",
            schema: "scoring",
            columns: table => new
            {
                EventId = table.Column<Guid>(type: "uuid", nullable: false),
                EventType = table.Column<string>(type: "character varying(200)", maxLength: 200, nullable: false),
                AggregateId = table.Column<Guid>(type: "uuid", nullable: false),
                ConsumedAtUtc = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false)
            },
            constraints: table => table.PrimaryKey("PK_inbox_messages", item => item.EventId));

        migrationBuilder.CreateTable(
            name: "outbox_messages",
            schema: "scoring",
            columns: table => new
            {
                Id = table.Column<Guid>(type: "uuid", nullable: false),
                EventType = table.Column<string>(type: "character varying(200)", maxLength: 200, nullable: false),
                SchemaVersion = table.Column<int>(type: "integer", nullable: false),
                AggregateId = table.Column<Guid>(type: "uuid", nullable: false),
                OccurredAtUtc = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                PayloadJson = table.Column<string>(type: "jsonb", nullable: false),
                CorrelationId = table.Column<string>(type: "character varying(64)", maxLength: 64, nullable: true),
                CausationId = table.Column<string>(type: "character varying(64)", maxLength: 64, nullable: true),
                Attempts = table.Column<int>(type: "integer", nullable: false, defaultValue: 0),
                NextAttemptAtUtc = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: true),
                LastError = table.Column<string>(type: "character varying(2000)", maxLength: 2000, nullable: true),
                ProcessedAtUtc = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: true)
            },
            constraints: table => table.PrimaryKey("PK_outbox_messages", item => item.Id));

        migrationBuilder.CreateIndex(
            name: "IX_graded_attempts_ExamVersionId",
            schema: "scoring",
            table: "graded_attempts",
            column: "ExamVersionId");

        migrationBuilder.CreateIndex(
            name: "IX_inbox_messages_AggregateId",
            schema: "scoring",
            table: "inbox_messages",
            column: "AggregateId");

        migrationBuilder.CreateIndex(
            name: "IX_outbox_messages_ProcessedAtUtc",
            schema: "scoring",
            table: "outbox_messages",
            column: "ProcessedAtUtc");

        migrationBuilder.CreateIndex(
            name: "IX_outbox_messages_AggregateId_EventType",
            schema: "scoring",
            table: "outbox_messages",
            columns: AggregateEventColumns,
            unique: true);
    }

    protected override void Down(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.DropTable(name: "graded_attempts", schema: "scoring");
        migrationBuilder.DropTable(name: "inbox_messages", schema: "scoring");
        migrationBuilder.DropTable(name: "outbox_messages", schema: "scoring");
    }
}
