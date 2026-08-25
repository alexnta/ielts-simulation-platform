using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using Ielts.Catalog.Domain;
using Microsoft.EntityFrameworkCore;

namespace Ielts.Catalog.Infrastructure;

/// <summary>
/// Imports reviewed external Reading source files as unpublished Catalog drafts.
/// Candidate JSON intentionally excludes every source answer field.
/// </summary>
public static class CatalogDraftImport
{
    private static readonly Guid ImportNamespace = Guid.Parse("bcedf690-b3bb-437f-a8df-ea6889a34f0d");

    private static readonly DraftSource[] Sources =
    [
        new(
            "datasets/synthetic_official_mocks/reading/ielts_reading_academic_001.json",
            "ACADEMIC-READING-SYNTHETIC-001",
            "Academic Reading Practice: Technology and Design"),
        new(
            "datasets/practice_drills/reading/ielts_reading_academic_band_9.0_test_001.json",
            "ACADEMIC-READING-BAND-9-001",
            "Academic Reading Mastery: Band 9"),
        new(
            "datasets/practice_drills/reading/ielts_reading_academic_band_8.0_test_001.json",
            "ACADEMIC-READING-BAND-8-001",
            "Academic Reading Practice: Advanced Sciences Band 8")
    ];

    public static async Task ImportAsync(
        CatalogDbContext dbContext,
        string sourceRoot,
        CancellationToken cancellationToken = default)
    {
        foreach (var source in Sources)
        {
            var sourcePath = Path.Combine(sourceRoot, source.RelativePath);
            if (!File.Exists(sourcePath) || await dbContext.Exams.AnyAsync(exam => exam.Code == source.Code, cancellationToken))
            {
                continue;
            }

            var exam = BuildDraft(source, await File.ReadAllTextAsync(sourcePath, cancellationToken));
            dbContext.Exams.Add(exam);
        }

        await dbContext.SaveChangesAsync(cancellationToken);
    }

    internal static Exam BuildDraft(DraftSource source, string sourceJson)
    {
        using var document = JsonDocument.Parse(sourceJson);
        return BuildDraft(source, document.RootElement);
    }

    private static Exam BuildDraft(DraftSource source, JsonElement root)
    {
        var sourceId = RequiredString(root, "id");
        var examId = DeterministicId($"exam:{sourceId}");
        var versionId = DeterministicId($"version:{sourceId}");
        var exam = new Exam(examId, source.Code, source.Name, ExamType.Academic);
        var version = new ExamVersion(versionId, examId, 1, ExamVersionStatus.Draft, string.Empty, null);
        var section = new Section(DeterministicId($"section:{sourceId}"), versionId, ExamSectionType.Reading, 3600, 1);
        version.Sections.Add(section);
        exam.Versions.Add(version);

        foreach (var sourcePassage in root.GetProperty("passages").EnumerateArray().OrderBy(item => item.GetProperty("passage_number").GetInt32()))
        {
            var passageId = RequiredString(sourcePassage, "id");
            var passageNumber = sourcePassage.GetProperty("passage_number").GetInt32();
            var part = new Part(
                DeterministicId($"part:{passageId}"),
                section.Id,
                passageNumber,
                RequiredString(sourcePassage, "title"),
                passageNumber);
            section.Parts.Add(part);

            foreach (var sourceGroup in sourcePassage.GetProperty("question_groups").EnumerateArray().OrderBy(item => item.GetProperty("group_order").GetInt32()))
            {
                var groupId = RequiredString(sourceGroup, "id");
                var group = new QuestionGroup(
                    DeterministicId($"group:{groupId}"),
                    part.Id,
                    QuestionTypeTitle(RequiredString(sourceGroup, "question_type")),
                    RequiredString(sourceGroup, "instructions"),
                    PassageContent(sourcePassage));
                part.QuestionGroups.Add(group);

                foreach (var sourceQuestion in sourceGroup.GetProperty("questions").EnumerateArray().OrderBy(item => item.GetProperty("question_order").GetInt32()))
                {
                    var sourceQuestionId = RequiredString(sourceQuestion, "id");
                    var type = MapQuestionType(RequiredString(sourceGroup, "question_type"));
                    var questionNumber = sourceQuestion.GetProperty("question_order").GetInt32();
                    group.Questions.Add(new Question(
                        DeterministicId($"question:{sourceQuestionId}"),
                        group.Id,
                        questionNumber,
                        type,
                        QuestionDefinition(sourceQuestion, sourceGroup, type, questionNumber),
                        AnswerKey(sourceQuestion),
                        questionNumber));
                }
            }
        }

        return exam;
    }

    private static string PassageContent(JsonElement passage) => JsonSerializer.Serialize(new
    {
        schemaVersion = CatalogPublication.ContentSchemaVersion,
        kind = "passage",
        title = RequiredString(passage, "title"),
        blocks = RequiredString(passage, "content")
            .Split("\n\n", StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries)
            .Select((text, index) => new { id = $"paragraph-{index + 1}", type = "paragraph", text })
    });

    private static string QuestionDefinition(JsonElement question, JsonElement group, QuestionType type, int number)
    {
        var prompt = OptionalString(question, "text");
        if (string.IsNullOrWhiteSpace(prompt))
        {
            prompt = $"Question {number}. {RequiredString(group, "instructions")}";
        }

        var definition = new Dictionary<string, object?>
        {
            ["schemaVersion"] = CatalogPublication.ContentSchemaVersion,
            ["prompt"] = prompt
        };

        if (type is QuestionType.GapFill or QuestionType.TableCompletion)
        {
            definition["blankId"] = $"blank-{number}";
            definition["blanks"] = CompletionBlanks(question, number);
        }

        if (type is QuestionType.MultipleChoice or QuestionType.MultipleSelect or QuestionType.Matching or QuestionType.MatchingHeadings)
        {
            definition["options"] = CandidateOptions(question);
        }

        return JsonSerializer.Serialize(definition);
    }

    private static List<object> CandidateOptions(JsonElement question)
    {
        if (question.TryGetProperty("options", out var options) && options.ValueKind == JsonValueKind.Array)
        {
            return options.EnumerateArray().Select((option, index) =>
            {
                var id = OptionalString(option, "id") ?? $"option-{index + 1}";
                var label = OptionalString(option, "label") ?? OptionalString(option, "text") ?? OptionalString(option, "gap_text") ?? id;
                return (object)new { id, label };
            }).ToList();
        }

        if (question.TryGetProperty("matching_pairs", out var pairs) && pairs.ValueKind == JsonValueKind.Array)
        {
            return pairs.EnumerateArray().Select((pair, index) =>
            {
                var id = OptionalString(pair, "id") ?? $"option-{index + 1}";
                return (object)new { id, label = OptionalString(pair, "right") ?? id };
            }).ToList();
        }

        throw new InvalidOperationException("A choice or matching question has no source options.");
    }

    private static List<object> CompletionBlanks(JsonElement question, int number)
    {
        if (!question.TryGetProperty("completion_gaps", out var gaps) || gaps.ValueKind != JsonValueKind.Array)
        {
            return new object[] { new { id = $"blank-{number}", label = "Answer" } }.ToList();
        }

        return gaps.EnumerateArray().Select((gap, index) =>
            (object)new
            {
                id = OptionalString(gap, "id") ?? $"blank-{number}-{index + 1}",
                label = OptionalString(gap, "gap_text") ?? "Answer"
            }).ToList();
    }

    private static string AnswerKey(JsonElement question)
    {
        var answers = new List<string>();
        if (question.TryGetProperty("accepted_answers", out var accepted) && accepted.ValueKind == JsonValueKind.Array)
        {
            foreach (var item in accepted.EnumerateArray())
            {
                var value = item.ValueKind == JsonValueKind.String ? item.GetString() : OptionalString(item, "text");
                if (!string.IsNullOrWhiteSpace(value))
                {
                    answers.Add(value);
                }
            }
        }

        var answer = OptionalString(question, "answer");
        if (!string.IsNullOrWhiteSpace(answer))
        {
            answers.Add(answer);
        }

        if (question.TryGetProperty("completion_gaps", out var gaps) && gaps.ValueKind == JsonValueKind.Array)
        {
            answers.AddRange(gaps.EnumerateArray().Select(gap => OptionalString(gap, "answer")).Where(value => !string.IsNullOrWhiteSpace(value))!);
        }

        return JsonSerializer.Serialize(new
        {
            schemaVersion = CatalogPublication.ContentSchemaVersion,
            acceptedAnswers = answers.Distinct(StringComparer.OrdinalIgnoreCase).ToArray()
        });
    }

    private static QuestionType MapQuestionType(string sourceType) => sourceType switch
    {
        "true-false-not-given" => QuestionType.TrueFalseNotGiven,
        "yes-no-not-given" => QuestionType.YesNoNotGiven,
        "multiple-choice" => QuestionType.MultipleChoice,
        "short-answer" or "summary-completion" => QuestionType.GapFill,
        "table-completion" => QuestionType.TableCompletion,
        "matching-headings" => QuestionType.MatchingHeadings,
        "matching-information" or "matching-sentence-endings" => QuestionType.Matching,
        _ => throw new InvalidOperationException($"Unsupported source question type '{sourceType}'.")
    };

    private static string QuestionTypeTitle(string sourceType) => sourceType.Replace('-', ' ');

    private static Guid DeterministicId(string name)
    {
        var namespaceBytes = ImportNamespace.ToByteArray();
        var nameBytes = Encoding.UTF8.GetBytes(name);
        var hash = SHA256.HashData(namespaceBytes.Concat(nameBytes).ToArray());
        return new Guid(hash[..16]);
    }

    private static string RequiredString(JsonElement element, string propertyName) =>
        OptionalString(element, propertyName) ?? throw new InvalidOperationException($"Source property '{propertyName}' is required.");

    private static string? OptionalString(JsonElement element, string propertyName) =>
        element.TryGetProperty(propertyName, out var property) && property.ValueKind == JsonValueKind.String
            ? property.GetString()
            : null;

    internal sealed record DraftSource(string RelativePath, string Code, string Name);
}
