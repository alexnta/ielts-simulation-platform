using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Ielts.Admin.Infrastructure.Migrations
{
    /// <inheritdoc />
    public partial class AddAdminRolesAndTokenRevocation : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            // Existing rows keep full admin access (Role = 1) and stay active with token version 0.
            migrationBuilder.AddColumn<int>(
                name: "Role",
                schema: "admin",
                table: "admin_users",
                type: "integer",
                nullable: false,
                defaultValue: 1);

            migrationBuilder.AddColumn<bool>(
                name: "IsActive",
                schema: "admin",
                table: "admin_users",
                type: "boolean",
                nullable: false,
                defaultValue: true);

            migrationBuilder.AddColumn<int>(
                name: "TokenVersion",
                schema: "admin",
                table: "admin_users",
                type: "integer",
                nullable: false,
                defaultValue: 0);
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropColumn(
                name: "Role",
                schema: "admin",
                table: "admin_users");

            migrationBuilder.DropColumn(
                name: "IsActive",
                schema: "admin",
                table: "admin_users");

            migrationBuilder.DropColumn(
                name: "TokenVersion",
                schema: "admin",
                table: "admin_users");
        }
    }
}
