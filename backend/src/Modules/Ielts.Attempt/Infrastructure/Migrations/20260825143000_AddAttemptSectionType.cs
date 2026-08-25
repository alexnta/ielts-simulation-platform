using Microsoft.EntityFrameworkCore.Migrations;
using Microsoft.EntityFrameworkCore.Infrastructure;

#nullable disable

namespace Ielts.Attempt.Infrastructure.Migrations;

[DbContext(typeof(AttemptDbContext))]
[Migration("20260825143000_AddAttemptSectionType")]
public partial class AddAttemptSectionType : Migration
{
    protected override void Up(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.AddColumn<string>(
            name: "SectionType",
            schema: "attempt",
            table: "attempts",
            type: "character varying(32)",
            maxLength: 32,
            nullable: false,
            defaultValue: "Listening");
    }

    protected override void Down(MigrationBuilder migrationBuilder)
    {
        migrationBuilder.DropColumn(
            name: "SectionType",
            schema: "attempt",
            table: "attempts");
    }
}
