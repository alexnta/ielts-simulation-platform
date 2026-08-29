using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

namespace Ielts.Catalog.Domain;

public static class CatalogPublication
{
    public const int ContentSchemaVersion = 1;

    public static void Publish(ExamVersion version, DateTimeOffset publishedAt)
    {
        ArgumentNullException.ThrowIfNull(version);

        var errors = Validate(version);
        if (errors.Count > 0)
        {
            throw new CatalogValidationException(errors);
        }

        version.SetContentHash(ComputeContentHash(version));
        version.Publish(publishedAt);
    }

    public static IReadOnlyList<string> Validate(ExamVersion version)
    {
        ArgumentNullException.ThrowIfNull(version);
        var errors = new List<string>();

        if (version.VersionNumber <= 0)
        {
            errors.Add("Version number must be positive.");
        }

        if (version.Sections.Count == 0)
        {
            errors.Add("An exam version must contain at least one section.");
        }

        AddDuplicateErrors(version.Sections, section => section.Type, "section type", errors);
        AddDuplicateErrors(version.Sections, section => section.DisplayOrder, "section display order", errors);

        foreach (var section in version.Sections)
        {
            var sectionPath = $"Section {section.Type}";
            if (section.DurationSeconds <= 0)
            {
                errors.Add($"{sectionPath} duration must be positive.");
            }

            if (section.Parts.Count == 0)
            {
                errors.Add($"{sectionPath} must contain at least one part.");
            }

            AddDuplicateErrors(section.Parts, part => part.Number, $"{sectionPath} part number", errors);
            AddDuplicateErrors(section.Parts, part => part.DisplayOrder, $"{sectionPath} part display order", errors);

            foreach (var part in section.Parts)
            {
                var partPath = $"{sectionPath}, part {part.Number}";
                if (string.IsNullOrWhiteSpace(part.Title))
                {
                    errors.Add($"{partPath} title is required.");
                }

                if (part.QuestionGroups.Count == 0)
                {
                    errors.Add($"{partPath} must contain at least one question group.");
                }

                foreach (var group in part.QuestionGroups)
                {
                    var groupPath = $"{partPath}, group {group.Id}";
                    ValidateGroupContent(group.ContentJson, section.Type, groupPath, errors);
                    AddDuplicateErrors(group.Questions, question => question.Number, $"{groupPath} question number", errors);
                    AddDuplicateErrors(group.Questions, question => question.DisplayOrder, $"{groupPath} question display order", errors);

                    if (group.Questions.Count == 0)
                    {
                        errors.Add($"{groupPath} must contain at least one question.");
                    }

                    foreach (var question in group.Questions)
                    {
                        ValidateQuestion(question, $"{groupPath}, question {question.Number}", errors);
                    }
                }
            }
        }

        return errors;
    }

    public static string ComputeContentHash(ExamVersion version)
    {
        ArgumentNullException.ThrowIfNull(version);
        var content = new StringBuilder();
        content.Append(version.Id).Append('|').Append(version.ExamId).Append('|').Append(version.VersionNumber);

        foreach (var section in version.Sections.OrderBy(item => item.DisplayOrder).ThenBy(item => item.Id))
        {
            content.Append('|').Append(section.Id).Append(':').Append(section.Type).Append(':')
                .Append(section.DurationSeconds).Append(':').Append(section.DisplayOrder);
            foreach (var part in section.Parts.OrderBy(item => item.DisplayOrder).ThenBy(item => item.Id))
            {
                content.Append('|').Append(part.Id).Append(':').Append(part.Number).Append(':')
                    .Append(part.Title).Append(':').Append(part.DisplayOrder);
                foreach (var group in part.QuestionGroups.OrderBy(item => item.Id))
                {
                    content.Append('|').Append(group.Id).Append(':').Append(group.Title).Append(':')
                        .Append(group.Instructions).Append(':').Append(CanonicalizeJson(group.ContentJson));
                    foreach (var question in group.Questions.OrderBy(item => item.DisplayOrder).ThenBy(item => item.Id))
                    {
                        content.Append('|').Append(question.Id).Append(':').Append(question.Number).Append(':')
                            .Append(question.Type).Append(':').Append(question.DisplayOrder).Append(':')
                            .Append(CanonicalizeJson(question.DefinitionJson)).Append(':')
                            .Append(CanonicalizeJson(question.AnswerKeyJson));
                    }
                }
            }
        }

        return Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(content.ToString())));
    }

    private static void ValidateGroupContent(
        string json,
        ExamSectionType sectionType,
        string path,
        List<string> errors)
    {
        if (!TryParseObject(json, path, errors, out var root))
        {
            return;
        }

        ValidateSchemaVersion(root, path, errors);
        var expectedKind = sectionType switch
        {
            ExamSectionType.Listening => "audio",
            ExamSectionType.Reading => "passage",
            ExamSectionType.Writing => "writing",
            _ => string.Empty
        };
        RequireString(root, "kind", path, errors, expectedKind);

        ValidateOptionalImage(root, path, errors);

        switch (expectedKind)
        {
            case "passage":
                RequireNonEmptyArray(root, "blocks", path, errors);
                break;
            case "audio":
                RequireObject(root, "media", path, errors);
                break;
            case "writing":
                RequireString(root, "taskLabel", path, errors);
                break;
        }
    }

    private static void ValidateQuestion(Question question, string path, List<string> errors)
    {
        if (question.Number <= 0)
        {
            errors.Add($"{path} number must be positive.");
        }

        if (!TryParseObject(question.DefinitionJson, $"{path} definition", errors, out var definition))
        {
            return;
        }

        ValidateSchemaVersion(definition, $"{path} definition", errors);
        RequireString(definition, "prompt", $"{path} definition", errors);
        ValidateOptionalImage(definition, $"{path} definition", errors);

        if (question.Type is QuestionType.MultipleChoice or QuestionType.MultipleSelect or
            QuestionType.Matching or QuestionType.MatchingHeadings)
        {
            RequireNonEmptyArray(definition, "options", $"{path} definition", errors);
        }

        if (question.Type is QuestionType.GapFill or QuestionType.TableCompletion)
        {
            RequireString(definition, "blankId", $"{path} definition", errors);
        }

        if (!TryParseObject(question.AnswerKeyJson, $"{path} answer key", errors, out var answerKey))
        {
            return;
        }

        ValidateSchemaVersion(answerKey, $"{path} answer key", errors);
        if (question.Type != QuestionType.Essay)
        {
            RequireNonEmptyArray(answerKey, "acceptedAnswers", $"{path} answer key", errors);
        }
    }

    /// <summary>
    /// An image is optional everywhere. When present it must be an object carrying a non-empty
    /// url; alt text is required so a diagram never reaches a candidate without a description.
    /// </summary>
    private static void ValidateOptionalImage(JsonElement root, string path, List<string> errors)
    {
        if (!root.TryGetProperty("image", out var image))
        {
            return;
        }

        if (image.ValueKind != JsonValueKind.Object)
        {
            errors.Add($"{path} image must be an object.");
            return;
        }

        RequireString(image, "url", $"{path} image", errors);
        RequireString(image, "alt", $"{path} image", errors);
    }

    private static bool TryParseObject(
        string json,
        string path,
        List<string> errors,
        out JsonElement root)
    {
        try
        {
            using var document = JsonDocument.Parse(json);
            if (document.RootElement.ValueKind != JsonValueKind.Object)
            {
                errors.Add($"{path} must be a JSON object.");
                root = default;
                return false;
            }

            root = document.RootElement.Clone();
            return true;
        }
        catch (JsonException exception)
        {
            errors.Add($"{path} contains invalid JSON: {exception.Message}");
            root = default;
            return false;
        }
    }

    private static void ValidateSchemaVersion(JsonElement root, string path, List<string> errors)
    {
        if (!root.TryGetProperty("schemaVersion", out var value) ||
            !value.TryGetInt32(out var schemaVersion) || schemaVersion != ContentSchemaVersion)
        {
            errors.Add($"{path} schemaVersion must be {ContentSchemaVersion}.");
        }
    }

    private static void RequireString(
        JsonElement root,
        string propertyName,
        string path,
        List<string> errors,
        string? expectedValue = null)
    {
        if (!root.TryGetProperty(propertyName, out var value) || value.ValueKind != JsonValueKind.String ||
            string.IsNullOrWhiteSpace(value.GetString()))
        {
            errors.Add($"{path} {propertyName} is required.");
            return;
        }

        if (expectedValue is not null && !string.Equals(value.GetString(), expectedValue, StringComparison.Ordinal))
        {
            errors.Add($"{path} {propertyName} must be '{expectedValue}'.");
        }
    }

    private static void RequireNonEmptyArray(
        JsonElement root,
        string propertyName,
        string path,
        List<string> errors)
    {
        if (!root.TryGetProperty(propertyName, out var value) ||
            value.ValueKind != JsonValueKind.Array || value.GetArrayLength() == 0)
        {
            errors.Add($"{path} {propertyName} must be a non-empty array.");
        }
    }

    private static void RequireObject(
        JsonElement root,
        string propertyName,
        string path,
        List<string> errors)
    {
        if (!root.TryGetProperty(propertyName, out var value) || value.ValueKind != JsonValueKind.Object)
        {
            errors.Add($"{path} {propertyName} must be an object.");
        }
    }

    private static void AddDuplicateErrors<T, TKey>(
        IEnumerable<T> items,
        Func<T, TKey> keySelector,
        string label,
        List<string> errors)
        where TKey : notnull
    {
        foreach (var duplicate in items.GroupBy(keySelector).Where(group => group.Count() > 1))
        {
            errors.Add($"Duplicate {label}: {duplicate.Key}.");
        }
    }

    private static string CanonicalizeJson(string json)
    {
        using var document = JsonDocument.Parse(json);
        using var stream = new MemoryStream();
        using (var writer = new Utf8JsonWriter(stream))
        {
            WriteCanonical(document.RootElement, writer);
        }

        return Encoding.UTF8.GetString(stream.ToArray());
    }

    private static void WriteCanonical(JsonElement element, Utf8JsonWriter writer)
    {
        switch (element.ValueKind)
        {
            case JsonValueKind.Object:
                writer.WriteStartObject();
                foreach (var property in element.EnumerateObject().OrderBy(item => item.Name, StringComparer.Ordinal))
                {
                    writer.WritePropertyName(property.Name);
                    WriteCanonical(property.Value, writer);
                }
                writer.WriteEndObject();
                break;
            case JsonValueKind.Array:
                writer.WriteStartArray();
                foreach (var item in element.EnumerateArray())
                {
                    WriteCanonical(item, writer);
                }
                writer.WriteEndArray();
                break;
            default:
                element.WriteTo(writer);
                break;
        }
    }
}

public sealed class CatalogValidationException(IReadOnlyList<string> errors)
    : InvalidOperationException($"Exam version cannot be published: {string.Join(" ", errors)}")
{
    public IReadOnlyList<string> Errors { get; } = errors;
}
