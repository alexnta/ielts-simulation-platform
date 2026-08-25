using Microsoft.EntityFrameworkCore.Infrastructure;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Ielts.Attempt.Infrastructure.Migrations;

[DbContext(typeof(AttemptDbContext))]
[Migration("20260825210000_AddMutationAndSubmissionIntegrity")]
public sealed class AddMutationAndSubmissionIntegrity : Migration
{
    private static readonly string[] AggregateEventColumns = ["AggregateId", "EventType"];

    protected override void Up(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.AddColumn<string>(
            name: "ReviewFlagsJson",
            schema: "attempt",
            table: "attempts",
            type: "jsonb",
            nullable: false,
            defaultValue: "{}");
        migrationBuilder.AddColumn<string>(
            name: "ClientSequencesJson",
            schema: "attempt",
            table: "attempts",
            type: "jsonb",
            nullable: false,
            defaultValue: "{}");
        migrationBuilder.AddColumn<string>(
            name: "SubmitIdempotencyKey",
            schema: "attempt",
            table: "attempts",
            type: "character varying(128)",
            maxLength: 128,
            nullable: true);
        migrationBuilder.AddColumn<string>(
            name: "SubmissionJson",
            schema: "attempt",
            table: "attempts",
            type: "jsonb",
            nullable: true);
        migrationBuilder.CreateTable(
            name: "outbox_messages",
            schema: "attempt",
            columns: table => new
            {
                Id = table.Column<Guid>(type: "uuid", nullable: false),
                EventType = table.Column<string>(type: "character varying(200)", maxLength: 200, nullable: false),
                SchemaVersion = table.Column<int>(type: "integer", nullable: false),
                AggregateId = table.Column<Guid>(type: "uuid", nullable: false),
                OccurredAtUtc = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false),
                PayloadJson = table.Column<string>(type: "jsonb", nullable: false),
                ProcessedAtUtc = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: true)
            },
            constraints: table => table.PrimaryKey("PK_outbox_messages", item => item.Id));
        migrationBuilder.CreateIndex(
            name: "IX_outbox_messages_ProcessedAtUtc",
            schema: "attempt",
            table: "outbox_messages",
            column: "ProcessedAtUtc");
        migrationBuilder.CreateIndex(
            name: "IX_outbox_messages_AggregateId_EventType",
            schema: "attempt",
            table: "outbox_messages",
            columns: AggregateEventColumns,
            unique: true);
    }

    protected override void Down(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.DropTable(name: "outbox_messages", schema: "attempt");
        migrationBuilder.DropColumn(name: "ReviewFlagsJson", schema: "attempt", table: "attempts");
        migrationBuilder.DropColumn(name: "ClientSequencesJson", schema: "attempt", table: "attempts");
        migrationBuilder.DropColumn(name: "SubmitIdempotencyKey", schema: "attempt", table: "attempts");
        migrationBuilder.DropColumn(name: "SubmissionJson", schema: "attempt", table: "attempts");
    }
}
