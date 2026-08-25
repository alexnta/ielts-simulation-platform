namespace Ielts.Catalog.Domain;

public sealed class Section
{
    private Section()
    {
    }

    public Section(Guid id, Guid examVersionId, ExamSectionType type, int durationSeconds, int displayOrder)
    {
        Id = id;
        ExamVersionId = examVersionId;
        Type = type;
        DurationSeconds = durationSeconds;
        DisplayOrder = displayOrder;
    }

    public Guid Id { get; private set; }

    public Guid ExamVersionId { get; private set; }

    public ExamSectionType Type { get; private set; }

    public int DurationSeconds { get; private set; }

    public int DisplayOrder { get; private set; }

    public ExamVersion ExamVersion { get; private set; } = null!;

    public ICollection<Part> Parts { get; private set; } = new List<Part>();
}
