using System.Text.Json;
using Ielts.Catalog.Domain;
using Ielts.Catalog.Infrastructure;
using Xunit;

namespace Ielts.Api.Tests;

public sealed class CatalogMultiSkillImportTests
{
    private const string MultiSkillSource = """
    {
      "id": "multi-1",
      "title": "Multi-skill",
      "test_type": "Academic",
      "sections": [
        {
          "type": "Listening",
          "duration_seconds": 1800,
          "parts": [
            {
              "id": "l-part-1",
              "part_number": 1,
              "title": "Part 1",
              "audio": { "url": "/media/p1.mp3", "allowSeek": false },
              "question_groups": [
                {
                  "id": "l-choice",
                  "group_order": 1,
                  "question_type": "multiple-choice",
                  "instructions": "Choose A, B or C.",
                  "questions": [
                    {
                      "id": "l-q1", "question_order": 1, "text": "Which one?",
                      "options": [{ "id": "A", "text": "First" }, { "id": "B", "text": "Second" }],
                      "accepted_answers": ["B"]
                    }
                  ]
                },
                {
                  "id": "l-map",
                  "group_order": 2,
                  "question_type": "matching-information",
                  "instructions": "Label the map.",
                  "image": { "url": "/media/map.png", "alt": "Site plan" },
                  "questions": [
                    {
                      "id": "l-q2", "question_order": 2, "text": "coffee room",
                      "options": [{ "id": "A", "text": "A" }, { "id": "B", "text": "B" }],
                      "accepted_answers": ["A"]
                    }
                  ]
                }
              ]
            }
          ]
        },
        {
          "type": "Writing",
          "duration_seconds": 3600,
          "tasks": [
            {
              "id": "w-1", "task": 1, "minimum_words": 150, "prompt": "Summarise the chart.",
              "image": { "url": "/media/chart.png", "alt": "Bar chart" }
            }
          ]
        }
      ]
    }
    """;

    private static readonly string[] ExpectedCombination = ["B", "C"];

    private static Exam Import(string json) =>
        CatalogDraftImport.BuildDraft(new CatalogDraftImport.DraftSource("path", "CODE-1", "Name"), json);

    private static QuestionGroup Group(Exam exam, ExamSectionType section, string title) =>
        exam.Versions.Single().Sections.Single(item => item.Type == section)
            .Parts.SelectMany(part => part.QuestionGroups)
            .Single(group => group.Title == title);

    [Fact]
    public void SectionsArrayBuildsEverySkillWithItsOwnDuration()
    {
        var version = Import(MultiSkillSource).Versions.Single();

        Assert.Equal(2, version.Sections.Count);
        Assert.Equal(1800, version.Sections.Single(s => s.Type == ExamSectionType.Listening).DurationSeconds);
        Assert.Equal(3600, version.Sections.Single(s => s.Type == ExamSectionType.Writing).DurationSeconds);
    }

    [Fact]
    public void ListeningGroupsCarryTheAudioAndItsPolicyFlags()
    {
        var group = Group(Import(MultiSkillSource), ExamSectionType.Listening, "multiple choice");

        using var content = JsonDocument.Parse(group.ContentJson);
        var media = content.RootElement.GetProperty("media");
        Assert.Equal("audio", content.RootElement.GetProperty("kind").GetString());
        Assert.Equal("/media/p1.mp3", media.GetProperty("url").GetString());
        Assert.False(media.GetProperty("allowSeek").GetBoolean());
        Assert.True(media.GetProperty("allowPause").GetBoolean());
    }

    [Fact]
    public void AFigureBelongsOnlyToItsOwnQuestionGroup()
    {
        var exam = Import(MultiSkillSource);

        var withMap = Group(exam, ExamSectionType.Listening, "matching information");
        var withoutMap = Group(exam, ExamSectionType.Listening, "multiple choice");

        using var mapped = JsonDocument.Parse(withMap.ContentJson);
        using var plain = JsonDocument.Parse(withoutMap.ContentJson);
        Assert.Equal("/media/map.png", mapped.RootElement.GetProperty("image").GetProperty("url").GetString());
        // Both groups share the part's audio, so the map must not leak onto the other group.
        Assert.False(plain.RootElement.TryGetProperty("image", out _));
    }

    [Fact]
    public void WritingTasksBecomeEssaysThatAreNeverAutoScored()
    {
        var exam = Import(MultiSkillSource);
        var section = exam.Versions.Single().Sections.Single(item => item.Type == ExamSectionType.Writing);
        var question = section.Parts.SelectMany(p => p.QuestionGroups).SelectMany(g => g.Questions).Single();

        Assert.Equal(QuestionType.Essay, question.Type);
        using var key = JsonDocument.Parse(question.AnswerKeyJson);
        Assert.Equal("manual", key.RootElement.GetProperty("evaluation").GetString());
        using var definition = JsonDocument.Parse(question.DefinitionJson);
        Assert.Equal(150, definition.RootElement.GetProperty("minimumWords").GetInt32());

        // A Task 1 chart belongs to the task, so it sits on the group the task became.
        var group = section.Parts.SelectMany(p => p.QuestionGroups).Single();
        using var content = JsonDocument.Parse(group.ContentJson);
        Assert.Equal("writing", content.RootElement.GetProperty("kind").GetString());
        Assert.Equal("/media/chart.png", content.RootElement.GetProperty("image").GetProperty("url").GetString());
    }

    [Fact]
    public void ALegacyTopLevelPassagesSourceStillImportsAsReading()
    {
        const string legacy = """
        {
          "id": "legacy-1",
          "passages": [
            {
              "id": "p1", "passage_number": 1, "title": "T", "content": "One.\n\nTwo.",
              "question_groups": [
                {
                  "id": "g1", "group_order": 1, "question_type": "true-false-not-given",
                  "instructions": "Choose one.",
                  "questions": [{ "id": "q1", "question_order": 1, "text": "S.", "accepted_answers": ["True"] }]
                }
              ]
            }
          ]
        }
        """;

        var version = Import(legacy).Versions.Single();

        Assert.Equal(ExamSectionType.Reading, version.Sections.Single().Type);
        Assert.Equal(3600, version.Sections.Single().DurationSeconds);
    }

    [Fact]
    public void MultipleSelectStoresOneCombinationAndTheTickLimit()
    {
        const string source = """
        {
          "id": "ms-1",
          "passages": [
            {
              "id": "p1", "passage_number": 1, "title": "T", "content": "One.\n\nTwo.",
              "question_groups": [
                {
                  "id": "g1", "group_order": 1, "question_type": "multiple-select",
                  "instructions": "Choose TWO letters.",
                  "questions": [
                    {
                      "id": "q1", "question_order": 1, "text": "Which TWO?",
                      "options": [{ "id": "A", "text": "a" }, { "id": "B", "text": "b" }, { "id": "C", "text": "c" }],
                      "accepted_answers": ["B", "C"]
                    }
                  ]
                }
              ]
            }
          ]
        }
        """;

        var question = Import(source).Versions.Single().Sections
            .SelectMany(s => s.Parts).SelectMany(p => p.QuestionGroups).SelectMany(g => g.Questions).Single();

        Assert.Equal(QuestionType.MultipleSelect, question.Type);
        using var definition = JsonDocument.Parse(question.DefinitionJson);
        Assert.Equal(2, definition.RootElement.GetProperty("maxSelections").GetInt32());

        // The grader compares against combinations, so the key is an array of arrays.
        using var key = JsonDocument.Parse(question.AnswerKeyJson);
        var accepted = key.RootElement.GetProperty("acceptedAnswers");
        var combination = Assert.Single(accepted.EnumerateArray().ToList());
        Assert.Equal(ExpectedCombination, combination.EnumerateArray().Select(item => item.GetString()!).ToArray());
    }

    [Fact]
    public void AnUnknownSectionTypeIsRejected()
    {
        const string source = """
        { "id": "bad-1", "sections": [ { "type": "Speaking", "parts": [] } ] }
        """;

        Assert.Throws<InvalidOperationException>(() => Import(source));
    }
}
