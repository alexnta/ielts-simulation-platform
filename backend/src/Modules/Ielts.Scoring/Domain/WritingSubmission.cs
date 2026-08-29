namespace Ielts.Scoring.Domain;

public enum WritingMarkingStatus
{
    PendingReview = 1,
    Marked = 2
}

/// <summary>
/// How a marker recorded a Writing band. Teachers may work through the four official IELTS
/// criteria and let the overall band be derived, or record a single overall band directly.
/// </summary>
public enum WritingMarkingMode
{
    Criteria = 1,
    Overall = 2
}

/// <summary>
/// One Writing task submitted by a candidate, awaiting or holding a human mark. Essays are
/// never scored automatically, so a submission starts as <see cref="WritingMarkingStatus.PendingReview"/>
/// and only carries a band once a marker saves one.
/// </summary>
public sealed class WritingSubmission
{
    private WritingSubmission()
    {
    }

    public WritingSubmission(
        Guid id,
        Guid attemptId,
        Guid examId,
        Guid examVersionId,
        Guid questionId,
        int taskNumber,
        string essayText,
        int wordCount,
        DateTimeOffset submittedAtUtc)
    {
        Id = id;
        AttemptId = attemptId;
        ExamId = examId;
        ExamVersionId = examVersionId;
        QuestionId = questionId;
        TaskNumber = taskNumber;
        EssayText = essayText;
        WordCount = wordCount;
        SubmittedAtUtc = submittedAtUtc;
        Status = WritingMarkingStatus.PendingReview;
    }

    public Guid Id { get; private set; }

    public Guid AttemptId { get; private set; }

    public Guid ExamId { get; private set; }

    public Guid ExamVersionId { get; private set; }

    public Guid QuestionId { get; private set; }

    public int TaskNumber { get; private set; }

    public string EssayText { get; private set; } = string.Empty;

    public int WordCount { get; private set; }

    public DateTimeOffset SubmittedAtUtc { get; private set; }

    public WritingMarkingStatus Status { get; private set; }

    public WritingMarkingMode? Mode { get; private set; }

    public decimal? TaskAchievement { get; private set; }

    public decimal? CoherenceCohesion { get; private set; }

    public decimal? LexicalResource { get; private set; }

    public decimal? GrammaticalRange { get; private set; }

    public decimal? OverallBand { get; private set; }

    public string? Feedback { get; private set; }

    public string? MarkedBy { get; private set; }

    public DateTimeOffset? MarkedAtUtc { get; private set; }

    /// <summary>Records a mark from the four criteria; the overall band is the rounded average.</summary>
    public void MarkByCriteria(
        decimal taskAchievement,
        decimal coherenceCohesion,
        decimal lexicalResource,
        decimal grammaticalRange,
        string? feedback,
        string markedBy,
        DateTimeOffset now)
    {
        RequireBand(taskAchievement, nameof(taskAchievement));
        RequireBand(coherenceCohesion, nameof(coherenceCohesion));
        RequireBand(lexicalResource, nameof(lexicalResource));
        RequireBand(grammaticalRange, nameof(grammaticalRange));

        Mode = WritingMarkingMode.Criteria;
        TaskAchievement = taskAchievement;
        CoherenceCohesion = coherenceCohesion;
        LexicalResource = lexicalResource;
        GrammaticalRange = grammaticalRange;
        OverallBand = RoundToHalfBand((taskAchievement + coherenceCohesion + lexicalResource + grammaticalRange) / 4m);
        Apply(feedback, markedBy, now);
    }

    /// <summary>Records a single overall band without the criteria breakdown.</summary>
    public void MarkOverall(decimal overallBand, string? feedback, string markedBy, DateTimeOffset now)
    {
        RequireBand(overallBand, nameof(overallBand));
        Mode = WritingMarkingMode.Overall;
        TaskAchievement = null;
        CoherenceCohesion = null;
        LexicalResource = null;
        GrammaticalRange = null;
        OverallBand = overallBand;
        Apply(feedback, markedBy, now);
    }

    private void Apply(string? feedback, string markedBy, DateTimeOffset now)
    {
        ArgumentException.ThrowIfNullOrWhiteSpace(markedBy);
        Feedback = string.IsNullOrWhiteSpace(feedback) ? null : feedback.Trim();
        MarkedBy = markedBy;
        MarkedAtUtc = now;
        Status = WritingMarkingStatus.Marked;
    }

    /// <summary>
    /// IELTS reports Writing to the nearest half band: an average ending in .25 rounds up to .5
    /// and one ending in .75 rounds up to the next whole band.
    /// </summary>
    public static decimal RoundToHalfBand(decimal average) =>
        Math.Round(average * 2m, MidpointRounding.AwayFromZero) / 2m;

    private static void RequireBand(decimal band, string name)
    {
        if (band < 0m || band > 9m || band % 0.5m != 0m)
        {
            throw new ArgumentOutOfRangeException(name, band, "A band must be between 0 and 9 in half-band steps.");
        }
    }
}
