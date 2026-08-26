using System.Text.Json;

namespace Ielts.Attempt.Domain;

/// <summary>
/// Latest write-behind state for an attempt grouped by client instance. Produced from the
/// Redis buffer by infrastructure; consumed by the aggregate during flushes.
/// </summary>
public sealed record BufferedAttemptState(
    IReadOnlyDictionary<string, long> ClientSequences,
    IReadOnlyDictionary<string, IReadOnlyDictionary<string, JsonElement>> ClientAnswers,
    IReadOnlyDictionary<string, IReadOnlyDictionary<string, bool>> ClientReviewFlags,
    DateTimeOffset? BufferedAtUtc);
