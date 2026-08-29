using System.Text.Json;
using Ielts.BuildingBlocks.Contracts;

namespace Ielts.Scoring.Domain;

public enum GradedOutcome
{
    Correct = 1,
    Incorrect = 2,
    Unanswered = 3,
    PendingManual = 4
}

/// <summary>
/// Objective evaluator for schema V1 answer keys ({ schemaVersion, acceptedAnswers }).
/// Normalization: trim, lowercase, collapse internal whitespace. Alternate accepted answers
/// are supported through multiple acceptedAnswers entries.
/// </summary>
public static class ObjectiveGrader
{
    public static GradedAttemptResultV1 Grade(
        AttemptSubmissionSnapshotV1 submission,
        IReadOnlyList<CatalogQuestionAnswerKeyV1> answerKeys,
        BandConversionTable bandConversion,
        DateTimeOffset gradedAtUtc)
    {
        ArgumentNullException.ThrowIfNull(submission);
        ArgumentNullException.ThrowIfNull(answerKeys);
        ArgumentNullException.ThrowIfNull(bandConversion);

        var keys = answerKeys
            .Where(key => string.Equals(key.SectionType, submission.SectionType, StringComparison.OrdinalIgnoreCase))
            .OrderBy(key => key.Number)
            .ToList();
        var outcomes = new List<GradedQuestionOutcomeV1>(keys.Count);
        var correct = 0;
        var answered = 0;
        var objective = 0;
        foreach (var key in keys)
        {
            submission.Answers.TryGetValue(key.QuestionId.ToString(), out var answer);
            var outcome = Evaluate(key, answer);
            if (outcome != GradedOutcome.PendingManual)
            {
                objective++;
                if (outcome != GradedOutcome.Unanswered)
                {
                    answered++;
                }
            }

            if (outcome == GradedOutcome.Correct)
            {
                correct++;
            }

            outcomes.Add(new GradedQuestionOutcomeV1(
                key.QuestionId,
                key.Number,
                key.Type,
                outcome != GradedOutcome.Unanswered,
                outcome == GradedOutcome.Correct,
                outcome.ToString()));
        }

        decimal? band = objective > 0 && bandConversion.TryConvert(correct, objective, out var converted) ? converted : null;
        return new GradedAttemptResultV1(
            ScoringContractVersions.GradedAttemptV1,
            submission.AttemptId,
            submission.ExamId,
            submission.ExamVersionId,
            submission.SectionType,
            submission.ContentHash,
            correct,
            objective,
            answered,
            band,
            bandConversion.Version,
            bandConversion.IsProvisional,
            gradedAtUtc,
            outcomes);
    }

    internal static GradedOutcome Evaluate(CatalogQuestionAnswerKeyV1 key, JsonElement? answer)
    {
        using var keyDocument = JsonDocument.Parse(key.AnswerKeyJson);
        var keyRoot = keyDocument.RootElement;
        if (!keyRoot.TryGetProperty("acceptedAnswers", out var acceptedAnswers) ||
            acceptedAnswers.ValueKind != JsonValueKind.Array || acceptedAnswers.GetArrayLength() == 0)
        {
            return GradedOutcome.PendingManual;
        }

        if (answer is not { } value)
        {
            return GradedOutcome.Unanswered;
        }

        if (IsBlank(value))
        {
            return GradedOutcome.Unanswered;
        }

        return IsMultipleSelect(key.Type)
            ? EvaluateMultipleSelect(value, acceptedAnswers) ? GradedOutcome.Correct : GradedOutcome.Incorrect
            : EvaluateSingle(value, acceptedAnswers) ? GradedOutcome.Correct : GradedOutcome.Incorrect;
    }

    private static bool EvaluateSingle(JsonElement answer, JsonElement acceptedAnswers)
    {
        if (answer.ValueKind != JsonValueKind.String)
        {
            return false;
        }

        var normalized = Normalize(answer.GetString()!);
        return acceptedAnswers.EnumerateArray().Any(candidate => candidate.ValueKind == JsonValueKind.String &&
            Normalize(candidate.GetString()!) == normalized);
    }

    private static bool EvaluateMultipleSelect(JsonElement answer, JsonElement acceptedAnswers)
    {
        if (answer.ValueKind != JsonValueKind.Array)
        {
            return false;
        }

        var selected = answer.EnumerateArray()
            .Where(item => item.ValueKind == JsonValueKind.String)
            .Select(item => Normalize(item.GetString()!))
            .OrderBy(item => item, StringComparer.Ordinal)
            .ToList();
        foreach (var candidate in acceptedAnswers.EnumerateArray())
        {
            if (candidate.ValueKind != JsonValueKind.Array)
            {
                continue;
            }

            var combination = candidate.EnumerateArray()
                .Where(item => item.ValueKind == JsonValueKind.String)
                .Select(item => Normalize(item.GetString()!))
                .OrderBy(item => item, StringComparer.Ordinal)
                .ToList();
            // Both lists are already sorted, so compare them element by element. Except() is a
            // set operation and would have accepted ["C","C"] as matching ["C","D"].
            if (selected.SequenceEqual(combination, StringComparer.Ordinal))
            {
                return true;
            }
        }

        return false;
    }

    internal static bool IsBlank(JsonElement value) => value.ValueKind switch
    {
        JsonValueKind.String => string.IsNullOrWhiteSpace(value.GetString()),
        JsonValueKind.Array => !value.EnumerateArray().Any(item => !IsBlank(item)),
        _ => true
    };

    internal static bool IsMultipleSelect(string questionType) =>
        string.Equals(questionType, "MultipleSelect", StringComparison.OrdinalIgnoreCase);

    public static string Normalize(string value) =>
        string.Join(' ', value.Split((char[]?)null, StringSplitOptions.RemoveEmptyEntries)).Trim().ToLowerInvariant();
}
