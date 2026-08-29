namespace Ielts.Report.Domain;

public sealed class AttemptReport
{
    private AttemptReport()
    {
    }

    public AttemptReport(
        Guid attemptId,
        Guid examId,
        Guid examVersionId,
        string sectionType,
        string contentHash,
        int correctCount,
        int objectiveQuestionCount,
        int answeredCount,
        decimal? band,
        int bandConversionVersion,
        bool isBandProvisional,
        DateTimeOffset gradedAtUtc,
        string resultJson)
    {
        Id = attemptId;
        ExamId = examId;
        ExamVersionId = examVersionId;
        SectionType = sectionType;
        ContentHash = contentHash;
        CorrectCount = correctCount;
        ObjectiveQuestionCount = objectiveQuestionCount;
        AnsweredCount = answeredCount;
        Band = band;
        BandConversionVersion = bandConversionVersion;
        IsBandProvisional = isBandProvisional;
        GradedAtUtc = gradedAtUtc;
        ResultJson = resultJson;
    }

    public Guid Id { get; private set; }

    public Guid ExamId { get; private set; }

    public Guid ExamVersionId { get; private set; }

    public string SectionType { get; private set; } = string.Empty;

    public string ContentHash { get; private set; } = string.Empty;

    public int CorrectCount { get; private set; }

    public int ObjectiveQuestionCount { get; private set; }

    public int AnsweredCount { get; private set; }

    public decimal? Band { get; private set; }

    public int BandConversionVersion { get; private set; }

    public bool IsBandProvisional { get; private set; }

    public DateTimeOffset GradedAtUtc { get; private set; }

    public string ResultJson { get; private set; } = "{}";

    /// <summary>Human Writing marks, set only once every task of the attempt has been marked.</summary>
    public string? WritingMarkJson { get; private set; }

    public void SetWritingMark(string writingMarkJson) => WritingMarkJson = writingMarkJson;

    public void Update(
        int correctCount,
        int objectiveQuestionCount,
        int answeredCount,
        decimal? band,
        int bandConversionVersion,
        bool isBandProvisional,
        DateTimeOffset gradedAtUtc,
        string resultJson)
    {
        CorrectCount = correctCount;
        ObjectiveQuestionCount = objectiveQuestionCount;
        AnsweredCount = answeredCount;
        Band = band;
        BandConversionVersion = bandConversionVersion;
        IsBandProvisional = isBandProvisional;
        GradedAtUtc = gradedAtUtc;
        ResultJson = resultJson;
    }
}

public enum ReportPdfJobStatus
{
    Pending = 1,
    Running = 2,
    Completed = 3,
    Failed = 4
}

public sealed class ReportPdfJob
{
    private ReportPdfJob()
    {
    }

    public ReportPdfJob(Guid id, Guid attemptId, DateTimeOffset createdAtUtc)
    {
        Id = id;
        AttemptId = attemptId;
        Status = ReportPdfJobStatus.Pending;
        CreatedAtUtc = createdAtUtc;
    }

    public Guid Id { get; private set; }

    public Guid AttemptId { get; private set; }

    public ReportPdfJobStatus Status { get; private set; }

    public DateTimeOffset CreatedAtUtc { get; private set; }

    public DateTimeOffset? StartedAtUtc { get; private set; }

    public DateTimeOffset? CompletedAtUtc { get; private set; }

    public string? Error { get; private set; }

    public byte[]? Pdf { get; private set; }

    public void Start(DateTimeOffset now)
    {
        Status = ReportPdfJobStatus.Running;
        StartedAtUtc = now;
    }

    public void Complete(DateTimeOffset now, byte[] pdf)
    {
        Status = ReportPdfJobStatus.Completed;
        CompletedAtUtc = now;
        Pdf = pdf;
        Error = null;
    }

    public void Fail(DateTimeOffset now, string error)
    {
        Status = ReportPdfJobStatus.Failed;
        CompletedAtUtc = now;
        Error = error.Length <= 2000 ? error : error[^2000..];
    }
}
