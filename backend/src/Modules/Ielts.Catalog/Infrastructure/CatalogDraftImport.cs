using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;
using Ielts.Catalog.Domain;
using Microsoft.EntityFrameworkCore;

namespace Ielts.Catalog.Infrastructure;

/// <summary>
/// Imports reviewed external Reading source files as unpublished Catalog drafts.
/// Candidate JSON intentionally excludes every source answer field. Table-completion rows
/// are split into one question per answer-bearing blank; summary-completion templates and
/// word banks become candidate-safe definition metadata.
/// </summary>
public static class CatalogDraftImport
{
    private static readonly Guid ImportNamespace = Guid.Parse("bcedf690-b3bb-437f-a8df-ea6889a34f0d");

    private const int DefaultReadingSeconds = 3600;
    private const int DefaultWritingSeconds = 3600;
    private const int DefaultListeningSeconds = 1800;

    private static readonly Regex WordBankPrefix = new("^[ \t]*([ivxlcdmIVXLCDM]+|\\d+)[.)][ \\t]*(.+)$", RegexOptions.Compiled);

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
        exam.Versions.Add(version);

        if (root.TryGetProperty("sections", out var sourceSections) && sourceSections.ValueKind == JsonValueKind.Array)
        {
            var displayOrder = 1;
            foreach (var sourceSection in sourceSections.EnumerateArray())
            {
                BuildSection(version, sourceId, sourceSection, displayOrder);
                displayOrder++;
            }

            if (version.Sections.Count == 0)
            {
                throw new InvalidOperationException("Source property 'sections' must contain at least one section.");
            }

            return exam;
        }

        // Legacy single-skill source: the root itself carries 'passages' and is always Reading.
        var reading = new Section(DeterministicId($"section:{sourceId}"), versionId, ExamSectionType.Reading, DefaultReadingSeconds, 1);
        version.Sections.Add(reading);
        BuildReadingParts(reading, root);
        return exam;
    }

    private static void BuildSection(ExamVersion version, string sourceId, JsonElement sourceSection, int displayOrder)
    {
        var type = RequiredString(sourceSection, "type").Trim().ToLowerInvariant();
        var duration = OptionalInt(sourceSection, "duration_seconds");
        switch (type)
        {
            case "reading":
            {
                var section = new Section(
                    DeterministicId($"section:{sourceId}:reading"),
                    version.Id,
                    ExamSectionType.Reading,
                    duration ?? DefaultReadingSeconds,
                    displayOrder);
                version.Sections.Add(section);
                BuildReadingParts(section, sourceSection);
                break;
            }

            case "writing":
            {
                var section = new Section(
                    DeterministicId($"section:{sourceId}:writing"),
                    version.Id,
                    ExamSectionType.Writing,
                    duration ?? DefaultWritingSeconds,
                    displayOrder);
                version.Sections.Add(section);
                BuildWritingParts(section, sourceSection, sourceId);
                break;
            }

            case "listening":
            {
                var section = new Section(
                    DeterministicId($"section:{sourceId}:listening"),
                    version.Id,
                    ExamSectionType.Listening,
                    duration ?? DefaultListeningSeconds,
                    displayOrder);
                version.Sections.Add(section);
                BuildListeningParts(section, sourceSection);
                break;
            }

            default:
                throw new InvalidOperationException($"Unsupported section type '{type}'. Use Reading, Writing or Listening.");
        }
    }

    private static void BuildReadingParts(Section section, JsonElement container)
    {
        foreach (var sourcePassage in container.GetProperty("passages").EnumerateArray()
            .OrderBy(item => item.GetProperty("passage_number").GetInt32()))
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

            var content = PassageContent(sourcePassage);
            foreach (var sourceGroup in sourcePassage.GetProperty("question_groups").EnumerateArray()
                .OrderBy(item => item.GetProperty("group_order").GetInt32()))
            {
                AddQuestionGroup(part, content, sourceGroup);
            }
        }
    }

    private static void BuildListeningParts(Section section, JsonElement sourceSection)
    {
        foreach (var sourcePart in sourceSection.GetProperty("parts").EnumerateArray()
            .OrderBy(item => item.GetProperty("part_number").GetInt32()))
        {
            var partId = RequiredString(sourcePart, "id");
            var partNumber = sourcePart.GetProperty("part_number").GetInt32();
            var part = new Part(
                DeterministicId($"part:{partId}"),
                section.Id,
                partNumber,
                RequiredString(sourcePart, "title"),
                partNumber);
            section.Parts.Add(part);

            var content = AudioContent(sourcePart);
            foreach (var sourceGroup in sourcePart.GetProperty("question_groups").EnumerateArray()
                .OrderBy(item => item.GetProperty("group_order").GetInt32()))
            {
                AddQuestionGroup(part, content, sourceGroup);
            }
        }
    }

    /// <summary>
    /// Writing sections carry one part holding one group per task. Essay questions are always
    /// scored manually, so they receive an evaluation marker instead of an accepted-answer list.
    /// </summary>
    private static void BuildWritingParts(Section section, JsonElement sourceSection, string sourceId)
    {
        var part = new Part(
            DeterministicId($"part:{sourceId}:writing"),
            section.Id,
            1,
            OptionalString(sourceSection, "title") ?? "Writing Tasks",
            1);
        section.Parts.Add(part);

        var ordinal = 1;
        foreach (var sourceTask in sourceSection.GetProperty("tasks").EnumerateArray())
        {
            var taskNumber = OptionalInt(sourceTask, "task") ?? ordinal;
            var taskId = OptionalString(sourceTask, "id") ?? $"{sourceId}:writing:{taskNumber}";
            var minimumWords = OptionalInt(sourceTask, "minimum_words") ?? (taskNumber == 1 ? 150 : 250);
            var label = OptionalString(sourceTask, "title") ?? $"Writing Task {taskNumber}";
            var groupContent = new Dictionary<string, object?>
            {
                ["schemaVersion"] = CatalogPublication.ContentSchemaVersion,
                ["kind"] = "writing",
                ["taskLabel"] = label,
                ["task"] = taskNumber,
                ["minimumWords"] = minimumWords
            };
            var taskImage = OptionalImage(sourceTask);
            if (taskImage is not null)
            {
                groupContent["image"] = taskImage;
            }

            var group = new QuestionGroup(
                DeterministicId($"group:{taskId}"),
                part.Id,
                label,
                OptionalString(sourceTask, "instructions") ?? $"Complete {label}.",
                JsonSerializer.Serialize(groupContent));
            part.QuestionGroups.Add(group);
            group.Questions.Add(new Question(
                DeterministicId($"question:{taskId}"),
                group.Id,
                taskNumber,
                QuestionType.Essay,
                JsonSerializer.Serialize(new
                {
                    schemaVersion = CatalogPublication.ContentSchemaVersion,
                    prompt = RequiredString(sourceTask, "prompt"),
                    task = taskNumber,
                    minimumWords
                }),
                JsonSerializer.Serialize(new
                {
                    schemaVersion = CatalogPublication.ContentSchemaVersion,
                    evaluation = "manual"
                }),
                taskNumber));
            ordinal++;
        }
    }

    private static void AddQuestionGroup(Part part, string contentJson, JsonElement sourceGroup)
    {
        var groupId = RequiredString(sourceGroup, "id");
        var sourceType = RequiredString(sourceGroup, "question_type");
        var group = new QuestionGroup(
            DeterministicId($"group:{groupId}"),
            part.Id,
            QuestionTypeTitle(sourceType),
            RequiredString(sourceGroup, "instructions"),
            WithGroupImage(contentJson, sourceGroup));
        part.QuestionGroups.Add(group);

        if (sourceType == "table-completion")
        {
            BuildTableCompletionGroup(sourceGroup, group);
        }
        else if (sourceType == "summary-completion")
        {
            BuildSummaryCompletionGroup(sourceGroup, group);
        }
        else
        {
            BuildStandardQuestions(sourceGroup, group, MapQuestionType(sourceType));
        }
    }

    /// <summary>Copies an optional candidate-safe image reference from a source group or question.</summary>
    private static Dictionary<string, object?>? OptionalImage(JsonElement element)
    {
        if (!element.TryGetProperty("image", out var image) || image.ValueKind != JsonValueKind.Object)
        {
            return null;
        }

        var url = OptionalString(image, "url");
        if (string.IsNullOrWhiteSpace(url))
        {
            return null;
        }

        // Alt text is deliberately NOT defaulted: an accessible description is the author's
        // job, and publication validation rejects a figure that arrives without one.
        var figure = new Dictionary<string, object?> { ["url"] = url };
        var alt = OptionalString(image, "alt");
        if (!string.IsNullOrWhiteSpace(alt))
        {
            figure["alt"] = alt;
        }

        return figure;
    }

    /// <summary>
    /// A figure declared on the group wins over one inherited from the part, so a map that
    /// belongs to one set of questions does not repeat above every group sharing the audio.
    /// </summary>
    private static string WithGroupImage(string contentJson, JsonElement sourceGroup)
    {
        var image = OptionalImage(sourceGroup);
        if (image is null)
        {
            return contentJson;
        }

        using var document = JsonDocument.Parse(contentJson);
        var merged = new Dictionary<string, object?>();
        foreach (var property in document.RootElement.EnumerateObject())
        {
            merged[property.Name] = property.Value.Clone();
        }

        merged["image"] = image;
        return JsonSerializer.Serialize(merged);
    }

    private static string AudioContent(JsonElement sourcePart)
    {
        var audio = sourcePart.TryGetProperty("audio", out var value) && value.ValueKind == JsonValueKind.Object
            ? value
            : throw new InvalidOperationException($"Listening part '{RequiredString(sourcePart, "id")}' requires an 'audio' object.");
        var content = new Dictionary<string, object?>
        {
            ["schemaVersion"] = CatalogPublication.ContentSchemaVersion,
            ["kind"] = "audio",
            ["media"] = new
            {
                url = RequiredString(audio, "url"),
                mimeType = OptionalString(audio, "mimeType") ?? "audio/mpeg",
                title = OptionalString(audio, "title") ?? RequiredString(sourcePart, "title"),
                allowPause = OptionalBool(audio, "allowPause") ?? true,
                allowSeek = OptionalBool(audio, "allowSeek") ?? true,
                allowReplay = OptionalBool(audio, "allowReplay") ?? true
            }
        };
        var image = OptionalImage(sourcePart);
        if (image is not null)
        {
            content["image"] = image;
        }

        return JsonSerializer.Serialize(content);
    }

    private static void BuildStandardQuestions(JsonElement sourceGroup, QuestionGroup group, QuestionType type)
    {
        var wordBankOptions = ParseWordBankOptions(sourceGroup);
        foreach (var sourceQuestion in sourceGroup.GetProperty("questions").EnumerateArray().OrderBy(item => item.GetProperty("question_order").GetInt32()))
        {
            var sourceQuestionId = RequiredString(sourceQuestion, "id");
            var questionNumber = sourceQuestion.GetProperty("question_order").GetInt32();
            group.Questions.Add(new Question(
                DeterministicId($"question:{sourceQuestionId}"),
                group.Id,
                questionNumber,
                type,
                StandardDefinition(sourceQuestion, sourceGroup, type, questionNumber, wordBankOptions),
                type == QuestionType.MultipleSelect ? MultipleSelectAnswerKey(sourceQuestion) : AnswerKey(sourceQuestion),
                questionNumber));
        }
    }

    private static void BuildTableCompletionGroup(JsonElement sourceGroup, QuestionGroup group)
    {
        var rows = sourceGroup.GetProperty("questions").EnumerateArray()
            .OrderBy(item => item.GetProperty("question_order").GetInt32())
            .ToList();
        var nextNumber = rows.Count > 0 ? rows[0].GetProperty("question_order").GetInt32() : 1;
        var skeletonRows = new List<List<Dictionary<string, object?>>>();
        var created = new List<(Question Question, int Number)>();
        foreach (var row in rows)
        {
            var cells = new List<Dictionary<string, object?>>();
            foreach (var gap in row.GetProperty("completion_gaps").EnumerateArray())
            {
                var text = OptionalString(gap, "gap_text") ?? string.Empty;
                var answer = OptionalString(gap, "answer");
                var cell = new Dictionary<string, object?> { ["text"] = text };
                if (!string.IsNullOrWhiteSpace(answer))
                {
                    var gapId = OptionalString(gap, "id") ?? $"gap-{skeletonRows.Count}-{cells.Count}";
                    var questionId = DeterministicId($"question:{RequiredString(row, "id")}:{gapId}");
                    cell["questionNumber"] = nextNumber;
                    cell["questionId"] = questionId.ToString();
                    cell["blankId"] = gapId;
                    var questionNumber = nextNumber;
                    created.Add((new Question(
                        questionId,
                        group.Id,
                        questionNumber,
                        QuestionType.TableCompletion,
                        TableBlankDefinition(questionNumber),
                        JsonSerializer.Serialize(new
                        {
                            schemaVersion = CatalogPublication.ContentSchemaVersion,
                            acceptedAnswers = new[] { answer }
                        }),
                        questionNumber), questionNumber));
                    nextNumber++;
                }

                cells.Add(cell);
            }

            skeletonRows.Add(cells);
        }

        var skeleton = JsonSerializer.Serialize(new
        {
            schemaVersion = CatalogPublication.ContentSchemaVersion,
            rows = skeletonRows
        });
        foreach (var (question, _) in created)
        {
            question.UpdateDefinition(WithTableSkeleton(question.DefinitionJson, skeleton));
            group.Questions.Add(question);
        }
    }

    private static string WithTableSkeleton(string definitionJson, string skeletonJson)
    {
        using var definition = JsonDocument.Parse(definitionJson);
        var merged = new Dictionary<string, object?>
        {
            ["schemaVersion"] = CatalogPublication.ContentSchemaVersion
        };
        foreach (var property in definition.RootElement.EnumerateObject())
        {
            merged[property.Name] = property.Value.Clone();
        }

        using var skeleton = JsonDocument.Parse(skeletonJson);
        merged["table"] = skeleton.RootElement.Clone();
        return JsonSerializer.Serialize(merged);
    }

    private static void BuildSummaryCompletionGroup(JsonElement sourceGroup, QuestionGroup group)
    {
        var template = sourceGroup.GetProperty("questions").EnumerateArray()
            .FirstOrDefault(item => (OptionalString(item, "text") ?? string.Empty).Contains("{{gap", StringComparison.Ordinal));
        var templateText = template.ValueKind == JsonValueKind.Object ? OptionalString(template, "text") ?? string.Empty : string.Empty;
        var wordBank = ParseWordBank(sourceGroup) ?? new List<string>();
        var nextNumber = sourceGroup.GetProperty("questions").EnumerateArray().Any()
            ? sourceGroup.GetProperty("questions").EnumerateArray().Min(item => item.GetProperty("question_order").GetInt32())
            : 1;
        var blankIndex = 0;
        foreach (var sourceQuestion in sourceGroup.GetProperty("questions").EnumerateArray().OrderBy(item => item.GetProperty("question_order").GetInt32()))
        {
            var answer = OptionalString(sourceQuestion, "answer");
            if (string.IsNullOrWhiteSpace(answer))
            {
                continue;
            }

            var sourceQuestionId = RequiredString(sourceQuestion, "id");
            var questionNumber = nextNumber;
            group.Questions.Add(new Question(
                DeterministicId($"question:{sourceQuestionId}"),
                group.Id,
                questionNumber,
                QuestionType.GapFill,
                SummaryBlankDefinition(questionNumber, blankIndex, wordBank, templateText),
                JsonSerializer.Serialize(new
                {
                    schemaVersion = CatalogPublication.ContentSchemaVersion,
                    acceptedAnswers = new[] { answer }
                }),
                questionNumber));
            nextNumber++;
            blankIndex++;
        }
    }

    private static string StandardDefinition(
        JsonElement question,
        JsonElement group,
        QuestionType type,
        int number,
        List<(string Id, string Label)>? wordBankOptions)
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

        var questionImage = OptionalImage(question);
        if (questionImage is not null)
        {
            definition["image"] = questionImage;
        }

        if (type is QuestionType.GapFill or QuestionType.TableCompletion)
        {
            definition["blankId"] = $"blank-{number}";
            definition["blanks"] = CompletionBlanks(question, number);
        }

        if (type is QuestionType.MultipleSelect)
        {
            var combinationSize = CombinationAnswers(question).Count;
            definition["maxSelections"] = combinationSize > 0 ? combinationSize : 2;
        }

        if (type is QuestionType.MultipleChoice or QuestionType.MultipleSelect or QuestionType.Matching or QuestionType.MatchingHeadings)
        {
            var options = CandidateOptions(question);
            if (options.Count == 0 && wordBankOptions is { Count: > 0 })
            {
                options = wordBankOptions.Select(option => (object)new { id = option.Id, label = option.Label }).ToList();
            }

            definition["options"] = options;
        }

        return JsonSerializer.Serialize(definition);
    }

    private static string TableBlankDefinition(int number) => JsonSerializer.Serialize(new
    {
        schemaVersion = CatalogPublication.ContentSchemaVersion,
        prompt = $"Question {number}. Complete the table.",
        blankId = $"blank-{number}"
    });

    private static string SummaryBlankDefinition(int number, int blankIndex, List<string> wordBank, string templateText) => JsonSerializer.Serialize(new
    {
        schemaVersion = CatalogPublication.ContentSchemaVersion,
        prompt = $"Blank {number}. Choose one word from the box.",
        blankId = $"blank-{number}",
        blankIndex,
        wordBank,
        summaryTemplate = templateText
    });

    private static List<(string Id, string Label)>? ParseWordBankOptions(JsonElement group)
    {
        var bank = ParseWordBank(group);
        return bank is { Count: > 0 } bankList
            ? bankList.Select(entry => ParseWordBankEntry(entry)).ToList()
            : null;
    }

    private static List<string>? ParseWordBank(JsonElement group)
    {
        if (group.TryGetProperty("word_bank", out var bank) && bank.ValueKind == JsonValueKind.Array && bank.GetArrayLength() > 0)
        {
            return bank.EnumerateArray().Select(entry => entry.GetString() ?? string.Empty).Where(entry => entry.Length > 0).ToList();
        }

        return null;
    }

    internal static (string Id, string Label) ParseWordBankEntry(string entry)
    {
        var match = WordBankPrefix.Match(entry);
        return match.Success
            ? (match.Groups[1].Value.ToLowerInvariant(), match.Groups[2].Value.Trim())
            : (entry.Trim(), entry.Trim());
    }

    private static string PassageContent(JsonElement passage)
    {
        var content = new Dictionary<string, object?>
        {
            ["schemaVersion"] = CatalogPublication.ContentSchemaVersion,
            ["kind"] = "passage",
            ["title"] = RequiredString(passage, "title"),
            ["blocks"] = RequiredString(passage, "content")
                .Split("\n\n", StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries)
                .Select((text, index) => new { id = $"paragraph-{index + 1}", type = "paragraph", text })
                .ToList()
        };
        var image = OptionalImage(passage);
        if (image is not null)
        {
            content["image"] = image;
        }

        return JsonSerializer.Serialize(content);
    }

    private static List<object> CandidateOptions(JsonElement question)
    {
        var options = new List<object>();
        if (question.TryGetProperty("options", out var questionOptions) && questionOptions.ValueKind == JsonValueKind.Array)
        {
            options.AddRange(questionOptions.EnumerateArray().Select((option, index) =>
            {
                var id = OptionalString(option, "id") ?? $"option-{index + 1}";
                var label = OptionalString(option, "label") ?? OptionalString(option, "text") ?? OptionalString(option, "gap_text") ?? id;
                return (object)new { id, label };
            }));
        }

        if (question.TryGetProperty("matching_pairs", out var pairs) && pairs.ValueKind == JsonValueKind.Array)
        {
            foreach (var (pair, index) in pairs.EnumerateArray().Select((item, index) => (item, index)))
            {
                var right = OptionalString(pair, "right");
                if (string.IsNullOrWhiteSpace(right))
                {
                    continue;
                }

                options.Add(new { id = right, label = right });
            }
        }

        return options;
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

    /// <summary>
    /// For a MultipleSelect question the source `accepted_answers` list is the one correct
    /// combination, so it is wrapped into the array-of-arrays shape the grader compares against.
    /// </summary>
    private static string MultipleSelectAnswerKey(JsonElement question)
    {
        var combination = CombinationAnswers(question);
        return JsonSerializer.Serialize(new
        {
            schemaVersion = CatalogPublication.ContentSchemaVersion,
            acceptedAnswers = combination.Count > 0 ? new[] { combination.ToArray() } : Array.Empty<string[]>()
        });
    }

    private static List<string> CombinationAnswers(JsonElement question)
    {
        var answers = new List<string>();
        if (question.TryGetProperty("accepted_answers", out var accepted) && accepted.ValueKind == JsonValueKind.Array)
        {
            answers.AddRange(accepted.EnumerateArray()
                .Where(item => item.ValueKind == JsonValueKind.String)
                .Select(item => item.GetString()!)
                .Where(item => !string.IsNullOrWhiteSpace(item)));
        }

        return answers;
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
        "multiple-select" => QuestionType.MultipleSelect,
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

    internal static Guid DeterministicIdForTest(string name) => DeterministicId(name);

    private static string RequiredString(JsonElement element, string propertyName) =>
        OptionalString(element, propertyName) ?? throw new InvalidOperationException($"Source property '{propertyName}' is required.");

    private static int? OptionalInt(JsonElement element, string propertyName) =>
        element.TryGetProperty(propertyName, out var property) && property.ValueKind == JsonValueKind.Number &&
        property.TryGetInt32(out var value)
            ? value
            : null;

    private static bool? OptionalBool(JsonElement element, string propertyName) =>
        element.TryGetProperty(propertyName, out var property) && property.ValueKind is JsonValueKind.True or JsonValueKind.False
            ? property.GetBoolean()
            : null;

    private static string? OptionalString(JsonElement element, string propertyName) =>
        element.TryGetProperty(propertyName, out var property) && property.ValueKind == JsonValueKind.String
            ? property.GetString()
            : null;

    internal sealed record DraftSource(string RelativePath, string Code, string Name);
}
