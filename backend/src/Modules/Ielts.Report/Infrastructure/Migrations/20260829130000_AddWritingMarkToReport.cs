using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Infrastructure;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Ielts.Report.Infrastructure.Migrations;

[DbContext(typeof(ReportDbContext))]
[Migration("20260829130000_AddWritingMarkToReport")]
public sealed class AddWritingMarkToReport : Migration
{
    protected override void Up(MigrationBuilder migrationBuilder) =>
        migrationBuilder.AddColumn<string>(
            name: "WritingMarkJson",
            schema: "report",
            table: "attempt_reports",
            type: "jsonb",
            nullable: true);

    protected override void Down(MigrationBuilder migrationBuilder) =>
        migrationBuilder.DropColumn(
            name: "WritingMarkJson",
            schema: "report",
            table: "attempt_reports");
}
