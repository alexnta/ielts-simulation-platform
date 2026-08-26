using System.Text.Json;
using Ielts.Catalog.Domain;
using Ielts.Catalog.Infrastructure;
using Xunit;

namespace Ielts.Api.Tests;

public sealed class CatalogDraftImportTests
{
    private const string SourceJson = """
    {
      "id": "source-1",
      "passages": [
        {
          "id": "passage-1",
          "passage_number": 1,
          "title": "Sample passage",
          "content": "Paragraph one.\n\nParagraph two.",
          "question_groups": [
            {
              "id": "group-table",
              "group_order": 1,
              "question_type": "table-completion",
              "instructions": "Complete the table below.",
              "questions": [
                {
                  "id": "row-1",
                  "question_order": 5,
                  "text": "Row 1",
                  "answer": "",
                  "completion_gaps": [
                    { "id": "h1", "gap_text": "Name", "answer": "" },
                    { "id": "h2", "gap_text": "Effect", "answer": "" }
                  ]
                },
                {
                  "id": "row-2",
                  "question_order": 6,
                  "text": "Row 2",
                  "answer": "",
                  "completion_gaps": [
                    { "id": "c1", "gap_text": "Hydroponics", "answer": "" },
                    { "id": "c2", "gap_text": "Nutrient-rich", "answer": "water" },
                    { "id": "c3", "gap_text": "Saves", "answer": "LED lighting" }
                  ]
                }
              ]
            },
            {
              "id": "group-headings",
              "group_order": 2,
              "question_type": "matching-headings",
              "instructions": "Choose the correct heading.",
              "word_bank": ["i. First heading", "ii. Second heading"],
              "questions": [
                { "id": "heading-q1", "question_order": 9, "text": "Paragraph A", "answer": "ii" }
              ]
            },
            {
              "id": "group-summary",
              "group_order": 3,
              "question_type": "summary-completion",
              "instructions": "Choose ONE WORD ONLY from the box.",
              "word_bank": ["alpha", "beta"],
              "questions": [
                {
                  "id": "summary-template",
                  "question_order": 10,
                  "text": "The system uses {{gap_a_0}} and {{gap_b_1}} together."
                },
                { "id": "summary-a", "question_order": 10, "text": "", "answer": "alpha" },
                { "id": "summary-b", "question_order": 11, "text": "", "answer": "beta" }
              ]
            }
          ]
        }
      ]
    }
    """;

    [Fact]
    public void BuildDraftSplitsTableBlanksAndKeepsSkeleton()
    {
        var exam = CatalogDraftImport.BuildDraft(new CatalogDraftImport.DraftSource("path", "CODE-1", "Name"), SourceJson);
        var version = exam.Versions.Single();
        var groups = version.Sections.Single().Parts.Single().QuestionGroups;

        var table = groups.Single(group => group.Id == DeterministicId("group:group-table"));
        Assert.Equal(2, table.Questions.Count);
        var water = table.Questions.Single(question => question.Number == 5);
        var lighting = table.Questions.Single(question => question.Number == 6);
        Assert.Equal(QuestionType.TableCompletion, water.Type);
        using var definition = JsonDocument.Parse(water.DefinitionJson);
        var rows = definition.RootElement.GetProperty("table").GetProperty("rows");
        Assert.Equal(2, rows.GetArrayLength());
        var row2 = rows[1].EnumerateArray().ToList();
        Assert.Equal("Nutrient-rich", row2[1].GetProperty("text").GetString());
        Assert.Equal(5, row2[1].GetProperty("questionNumber").GetInt32());
        Assert.Equal("Hydroponics", row2[0].GetProperty("text").GetString());
        Assert.False(row2[0].TryGetProperty("questionNumber", out _));
        Assert.Equal(water.Id.ToString(), row2[1].GetProperty("questionId").GetString());
        Assert.Equal("LED lighting", AcceptedAnswers(lighting)[0]);
    }

    [Fact]
    public void BuildDraftUsesWordBankForMatchingHeadings()
    {
        var exam = CatalogDraftImport.BuildDraft(new CatalogDraftImport.DraftSource("path", "CODE-1", "Name"), SourceJson);
        var group = exam.Versions.Single().Sections.Single().Parts.Single().QuestionGroups
            .Single(item => item.Id == DeterministicId("group:group-headings"));
        var question = group.Questions.Single();
        Assert.Equal(QuestionType.MatchingHeadings, question.Type);
        using var definition = JsonDocument.Parse(question.DefinitionJson);
        var options = definition.RootElement.GetProperty("options").EnumerateArray().ToList();
        Assert.Equal(2, options.Count);
        Assert.Equal("i", options[0].GetProperty("id").GetString());
        Assert.Equal("First heading", options[0].GetProperty("label").GetString());
        Assert.Equal("ii", AcceptedAnswers(question)[0]);
    }

    [Fact]
    public void BuildDraftBuildsSummaryWordBankQuestions()
    {
        var exam = CatalogDraftImport.BuildDraft(new CatalogDraftImport.DraftSource("path", "CODE-1", "Name"), SourceJson);
        var group = exam.Versions.Single().Sections.Single().Parts.Single().QuestionGroups
            .Single(item => item.Id == DeterministicId("group:group-summary"));
        Assert.Equal(2, group.Questions.Count);
        foreach (var question in group.Questions)
        {
            Assert.Equal(QuestionType.GapFill, question.Type);
            using var definition = JsonDocument.Parse(question.DefinitionJson);
            Assert.Equal("The system uses {{gap_a_0}} and {{gap_b_1}} together.", definition.RootElement.GetProperty("summaryTemplate").GetString());
            Assert.Equal(2, definition.RootElement.GetProperty("wordBank").GetArrayLength());
        }

        var first = group.Questions.OrderBy(question => question.Number).First();
        using var firstDefinition = JsonDocument.Parse(first.DefinitionJson);
        Assert.Equal(0, firstDefinition.RootElement.GetProperty("blankIndex").GetInt32());
        Assert.Equal("alpha", AcceptedAnswers(first)[0]);
    }

    [Fact]
    public void BuildDraftPassesPublicationValidation()
    {
        var exam = CatalogDraftImport.BuildDraft(new CatalogDraftImport.DraftSource("path", "CODE-1", "Name"), SourceJson);
        var version = exam.Versions.Single();
        Assert.Empty(CatalogPublication.Validate(version));
    }

    private static List<string> AcceptedAnswers(Question question)
    {
        using var key = JsonDocument.Parse(question.AnswerKeyJson);
        return key.RootElement.GetProperty("acceptedAnswers").EnumerateArray().Select(item => item.GetString()!).ToList();
    }

    private static Guid DeterministicId(string name) => CatalogDraftImport.DeterministicIdForTest(name);
}
