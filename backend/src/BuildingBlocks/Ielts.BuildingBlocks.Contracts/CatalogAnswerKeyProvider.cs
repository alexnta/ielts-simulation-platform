namespace Ielts.BuildingBlocks.Contracts;

public sealed record CatalogQuestionAnswerKeyV1(
    Guid QuestionId,
    string SectionType,
    int Number,
    string Type,
    string AnswerKeyJson);

/// <summary>
/// Server-side answer key projection for the Scoring module. Never exposed through HTTP;
/// answer keys must not reach the SPA.
/// </summary>
public interface ICatalogAnswerKeyProvider
{
    Task<IReadOnlyList<CatalogQuestionAnswerKeyV1>?> GetPublishedAnswerKeysAsync(
        Guid examVersionId,
        CancellationToken cancellationToken);
}
