namespace Ielts.Catalog.Domain;

public sealed class QuestionGroup
{
    private QuestionGroup()
    {
    }

    public QuestionGroup(Guid id, Guid partId, string title, string instructions, string contentJson)
    {
        Id = id;
        PartId = partId;
        Title = title;
        Instructions = instructions;
        ContentJson = contentJson;
    }

    public Guid Id { get; private set; }

    public Guid PartId { get; private set; }

    public string Title { get; private set; } = string.Empty;

    public string Instructions { get; private set; } = string.Empty;

    public string ContentJson { get; private set; } = "{}";

    public Part Part { get; private set; } = null!;

    public ICollection<Question> Questions { get; private set; } = new List<Question>();
}
