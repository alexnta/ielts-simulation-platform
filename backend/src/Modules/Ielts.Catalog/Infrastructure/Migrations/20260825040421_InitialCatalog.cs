#pragma warning disable CA1861
using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Ielts.Catalog.Infrastructure.Migrations
{
    /// <inheritdoc />
    public partial class InitialCatalog : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.EnsureSchema(
                name: "catalog");

            migrationBuilder.CreateTable(
                name: "exams",
                schema: "catalog",
                columns: table => new
                {
                    Id = table.Column<Guid>(type: "uuid", nullable: false),
                    Code = table.Column<string>(type: "character varying(100)", maxLength: 100, nullable: false),
                    Name = table.Column<string>(type: "character varying(200)", maxLength: 200, nullable: false),
                    Type = table.Column<string>(type: "character varying(32)", maxLength: 32, nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_exams", x => x.Id);
                });

            migrationBuilder.CreateTable(
                name: "exam_versions",
                schema: "catalog",
                columns: table => new
                {
                    Id = table.Column<Guid>(type: "uuid", nullable: false),
                    ExamId = table.Column<Guid>(type: "uuid", nullable: false),
                    VersionNumber = table.Column<int>(type: "integer", nullable: false),
                    Status = table.Column<string>(type: "character varying(32)", maxLength: 32, nullable: false),
                    ContentHash = table.Column<string>(type: "character varying(128)", maxLength: 128, nullable: false),
                    PublishedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: true),
                    CreatedAt = table.Column<DateTimeOffset>(type: "timestamp with time zone", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_exam_versions", x => x.Id);
                    table.CheckConstraint("ck_exam_versions_version_number_positive", "\"VersionNumber\" > 0");
                    table.ForeignKey(
                        name: "FK_exam_versions_exams_ExamId",
                        column: x => x.ExamId,
                        principalSchema: "catalog",
                        principalTable: "exams",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.Restrict);
                });

            migrationBuilder.CreateTable(
                name: "sections",
                schema: "catalog",
                columns: table => new
                {
                    Id = table.Column<Guid>(type: "uuid", nullable: false),
                    ExamVersionId = table.Column<Guid>(type: "uuid", nullable: false),
                    Type = table.Column<string>(type: "character varying(32)", maxLength: 32, nullable: false),
                    DurationSeconds = table.Column<int>(type: "integer", nullable: false),
                    DisplayOrder = table.Column<int>(type: "integer", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_sections", x => x.Id);
                    table.CheckConstraint("ck_sections_duration_positive", "\"DurationSeconds\" > 0");
                    table.ForeignKey(
                        name: "FK_sections_exam_versions_ExamVersionId",
                        column: x => x.ExamVersionId,
                        principalSchema: "catalog",
                        principalTable: "exam_versions",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.Cascade);
                });

            migrationBuilder.CreateTable(
                name: "parts",
                schema: "catalog",
                columns: table => new
                {
                    Id = table.Column<Guid>(type: "uuid", nullable: false),
                    SectionId = table.Column<Guid>(type: "uuid", nullable: false),
                    Number = table.Column<int>(type: "integer", nullable: false),
                    Title = table.Column<string>(type: "character varying(200)", maxLength: 200, nullable: false),
                    DisplayOrder = table.Column<int>(type: "integer", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_parts", x => x.Id);
                    table.CheckConstraint("ck_parts_number_positive", "\"Number\" > 0");
                    table.ForeignKey(
                        name: "FK_parts_sections_SectionId",
                        column: x => x.SectionId,
                        principalSchema: "catalog",
                        principalTable: "sections",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.Cascade);
                });

            migrationBuilder.CreateTable(
                name: "question_groups",
                schema: "catalog",
                columns: table => new
                {
                    Id = table.Column<Guid>(type: "uuid", nullable: false),
                    PartId = table.Column<Guid>(type: "uuid", nullable: false),
                    Title = table.Column<string>(type: "character varying(200)", maxLength: 200, nullable: false),
                    Instructions = table.Column<string>(type: "character varying(2000)", maxLength: 2000, nullable: false),
                    ContentJson = table.Column<string>(type: "jsonb", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_question_groups", x => x.Id);
                    table.ForeignKey(
                        name: "FK_question_groups_parts_PartId",
                        column: x => x.PartId,
                        principalSchema: "catalog",
                        principalTable: "parts",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.Cascade);
                });

            migrationBuilder.CreateTable(
                name: "questions",
                schema: "catalog",
                columns: table => new
                {
                    Id = table.Column<Guid>(type: "uuid", nullable: false),
                    QuestionGroupId = table.Column<Guid>(type: "uuid", nullable: false),
                    Number = table.Column<int>(type: "integer", nullable: false),
                    Type = table.Column<string>(type: "character varying(32)", maxLength: 32, nullable: false),
                    DefinitionJson = table.Column<string>(type: "jsonb", nullable: false),
                    AnswerKeyJson = table.Column<string>(type: "jsonb", nullable: false),
                    DisplayOrder = table.Column<int>(type: "integer", nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_questions", x => x.Id);
                    table.CheckConstraint("ck_questions_number_positive", "\"Number\" > 0");
                    table.ForeignKey(
                        name: "FK_questions_question_groups_QuestionGroupId",
                        column: x => x.QuestionGroupId,
                        principalSchema: "catalog",
                        principalTable: "question_groups",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.Cascade);
                });

            migrationBuilder.CreateIndex(
                name: "IX_exam_versions_ExamId_VersionNumber",
                schema: "catalog",
                table: "exam_versions",
                columns: new[] { "ExamId", "VersionNumber" },
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_exams_Code",
                schema: "catalog",
                table: "exams",
                column: "Code",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_parts_SectionId_DisplayOrder",
                schema: "catalog",
                table: "parts",
                columns: new[] { "SectionId", "DisplayOrder" },
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_parts_SectionId_Number",
                schema: "catalog",
                table: "parts",
                columns: new[] { "SectionId", "Number" },
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_question_groups_PartId",
                schema: "catalog",
                table: "question_groups",
                column: "PartId");

            migrationBuilder.CreateIndex(
                name: "IX_questions_QuestionGroupId_DisplayOrder",
                schema: "catalog",
                table: "questions",
                columns: new[] { "QuestionGroupId", "DisplayOrder" },
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_questions_QuestionGroupId_Number",
                schema: "catalog",
                table: "questions",
                columns: new[] { "QuestionGroupId", "Number" },
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_sections_ExamVersionId_DisplayOrder",
                schema: "catalog",
                table: "sections",
                columns: new[] { "ExamVersionId", "DisplayOrder" },
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_sections_ExamVersionId_Type",
                schema: "catalog",
                table: "sections",
                columns: new[] { "ExamVersionId", "Type" },
                unique: true);
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropTable(
                name: "questions",
                schema: "catalog");

            migrationBuilder.DropTable(
                name: "question_groups",
                schema: "catalog");

            migrationBuilder.DropTable(
                name: "parts",
                schema: "catalog");

            migrationBuilder.DropTable(
                name: "sections",
                schema: "catalog");

            migrationBuilder.DropTable(
                name: "exam_versions",
                schema: "catalog");

            migrationBuilder.DropTable(
                name: "exams",
                schema: "catalog");
        }
    }
}
