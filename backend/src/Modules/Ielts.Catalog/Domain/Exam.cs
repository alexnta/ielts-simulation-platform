namespace Ielts.Catalog.Domain;

public sealed class Exam
{
    private Exam()
    {
    }

    public Exam(Guid id, string code, string name, ExamType type)
    {
        Id = id;
        Code = code;
        Name = name;
        Type = type;
    }

    public Guid Id { get; private set; }

    public string Code { get; private set; } = string.Empty;

    public string Name { get; private set; } = string.Empty;

    public ExamType Type { get; private set; }

    public ICollection<ExamVersion> Versions { get; private set; } = new List<ExamVersion>();
}
