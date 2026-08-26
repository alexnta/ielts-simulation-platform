using Ielts.BuildingBlocks.Contracts;
using Ielts.Catalog.Domain;
using Microsoft.EntityFrameworkCore;

namespace Ielts.Catalog.Infrastructure;

public sealed class CatalogAnswerKeyService(CatalogDbContext dbContext) : ICatalogAnswerKeyProvider
{
    public async Task<IReadOnlyList<CatalogQuestionAnswerKeyV1>?> GetPublishedAnswerKeysAsync(
        Guid examVersionId,
        CancellationToken cancellationToken)
    {
        var published = await dbContext.ExamVersions
            .AsNoTracking()
            .AnyAsync(version => version.Id == examVersionId && version.Status == ExamVersionStatus.Published, cancellationToken);
        if (!published)
        {
            return null;
        }

        return await dbContext.Questions
            .AsNoTracking()
            .Where(question => question.QuestionGroup.Part.Section.ExamVersionId == examVersionId)
            .Select(question => new CatalogQuestionAnswerKeyV1(
                question.Id,
                question.QuestionGroup.Part.Section.Type.ToString(),
                question.Number,
                question.Type.ToString(),
                question.AnswerKeyJson))
            .ToListAsync(cancellationToken);
    }
}
