namespace Ielts.Catalog.Domain;

public sealed class ExamVersion
{
    private ExamVersion()
    {
    }

    public ExamVersion(Guid id, Guid examId, int versionNumber, ExamVersionStatus status, string contentHash, DateTimeOffset? publishedAt)
    {
        Id = id;
        ExamId = examId;
        VersionNumber = versionNumber;
        Status = status;
        ContentHash = contentHash;
        PublishedAt = publishedAt;
    }

    public Guid Id { get; private set; }

    public Guid ExamId { get; private set; }

    public int VersionNumber { get; private set; }

    public ExamVersionStatus Status { get; private set; }

    public string ContentHash { get; private set; } = string.Empty;

    public DateTimeOffset? PublishedAt { get; private set; }

    public DateTimeOffset CreatedAt { get; private set; } = DateTimeOffset.UtcNow;

    public Exam Exam { get; private set; } = null!;

    public ICollection<Section> Sections { get; private set; } = new List<Section>();

    public void Publish(DateTimeOffset publishedAt)
    {
        if (Status == ExamVersionStatus.Published)
        {
            return;
        }

        Status = ExamVersionStatus.Published;
        PublishedAt = publishedAt;
    }

    internal void SetContentHash(string contentHash)
    {
        if (Status == ExamVersionStatus.Published && !string.IsNullOrEmpty(ContentHash))
        {
            throw new InvalidOperationException("A published exam version cannot change its content hash.");
        }

        ContentHash = contentHash;
    }
}
