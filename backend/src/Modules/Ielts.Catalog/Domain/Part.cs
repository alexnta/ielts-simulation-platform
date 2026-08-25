namespace Ielts.Catalog.Domain;

public sealed class Part
{
    private Part()
    {
    }

    public Part(Guid id, Guid sectionId, int number, string title, int displayOrder)
    {
        Id = id;
        SectionId = sectionId;
        Number = number;
        Title = title;
        DisplayOrder = displayOrder;
    }

    public Guid Id { get; private set; }

    public Guid SectionId { get; private set; }

    public int Number { get; private set; }

    public string Title { get; private set; } = string.Empty;

    public int DisplayOrder { get; private set; }

    public Section Section { get; private set; } = null!;

    public ICollection<QuestionGroup> QuestionGroups { get; private set; } = new List<QuestionGroup>();
}
