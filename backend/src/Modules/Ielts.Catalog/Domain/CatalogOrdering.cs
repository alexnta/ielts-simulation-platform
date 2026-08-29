namespace Ielts.Catalog.Domain;

/// <summary>
/// Display ordering for question groups. Group identity is a deterministic hash, so ordering by
/// Id put groups in an arbitrary order and a candidate could see questions 18-22 before 14-17.
/// Exam order is the order of the questions a group holds.
/// </summary>
/// <remarks>
/// This is presentation only. <see cref="CatalogPublication.ComputeContentHash"/> deliberately
/// keeps ordering by Id so the hash of an already-published version never changes.
/// Only use this over entities already loaded into memory; the SQL read projections express
/// the same ordering inline because EF cannot translate a helper call.
/// </remarks>
public static class CatalogOrdering
{
    public static int GroupOrder(QuestionGroup group)
    {
        ArgumentNullException.ThrowIfNull(group);
        return group.Questions.Count == 0 ? int.MaxValue : group.Questions.Min(question => question.DisplayOrder);
    }
}
