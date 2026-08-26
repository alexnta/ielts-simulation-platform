using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Infrastructure;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Ielts.Attempt.Infrastructure.Migrations;

[DbContext(typeof(AttemptDbContext))]
[Migration("20260826120000_AddOutboxDispatchState")]
public sealed class AddOutboxDispatchState : Migration
{
    protected override void Up(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.AddColumn<int>(
            name: "Attempts",
            schema: "attempt",
            table: "outbox_messages",
            type: "integer",
            nullable: false,
            defaultValue: 0);
        migrationBuilder.AddColumn<DateTimeOffset>(
            name: "NextAttemptAtUtc",
            schema: "attempt",
            table: "outbox_messages",
            type: "timestamp with time zone",
            nullable: true);
        migrationBuilder.AddColumn<string>(
            name: "LastError",
            schema: "attempt",
            table: "outbox_messages",
            type: "character varying(2000)",
            maxLength: 2000,
            nullable: true);
        migrationBuilder.AddColumn<string>(
            name: "CorrelationId",
            schema: "attempt",
            table: "outbox_messages",
            type: "character varying(64)",
            maxLength: 64,
            nullable: true);
        migrationBuilder.AddColumn<string>(
            name: "CausationId",
            schema: "attempt",
            table: "outbox_messages",
            type: "character varying(64)",
            maxLength: 64,
            nullable: true);
    }

    protected override void Down(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.DropColumn(name: "Attempts", schema: "attempt", table: "outbox_messages");
        migrationBuilder.DropColumn(name: "NextAttemptAtUtc", schema: "attempt", table: "outbox_messages");
        migrationBuilder.DropColumn(name: "LastError", schema: "attempt", table: "outbox_messages");
        migrationBuilder.DropColumn(name: "CorrelationId", schema: "attempt", table: "outbox_messages");
        migrationBuilder.DropColumn(name: "CausationId", schema: "attempt", table: "outbox_messages");
    }
}
