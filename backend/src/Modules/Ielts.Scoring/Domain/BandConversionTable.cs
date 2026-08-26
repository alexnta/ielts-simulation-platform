namespace Ielts.Scoring.Domain;

/// <summary>
/// Versioned raw-to-band conversion. V1 thresholds are a provisional approximation of the
/// published Academic Reading/Listening scale expressed as fraction of correct answers;
/// they are NOT an official IELTS conversion and must not be marketed as one.
/// </summary>
public sealed class BandConversionTable
{
    public static BandConversionTable V1 { get; } = new(
        ScoringBandVersions.ConversionV1,
        isProvisional: true,
        thresholds:
        [
            (0.975m, 9.0m),
            (0.925m, 8.5m),
            (0.875m, 8.0m),
            (0.825m, 7.5m),
            (0.750m, 7.0m),
            (0.675m, 6.5m),
            (0.575m, 6.0m),
            (0.475m, 5.5m),
            (0.375m, 5.0m),
            (0.325m, 4.5m),
            (0.250m, 4.0m),
            (0.200m, 3.5m),
            (0.150m, 3.0m),
            (0.100m, 2.5m)
        ]);

    private BandConversionTable(int version, bool isProvisional, (decimal MinFraction, decimal Band)[] thresholds)
    {
        Version = version;
        IsProvisional = isProvisional;
        Thresholds = thresholds;
    }

    public int Version { get; }

    public bool IsProvisional { get; }

    private (decimal MinFraction, decimal Band)[] Thresholds { get; }

    public bool TryConvert(int correctCount, int totalQuestions, out decimal band)
    {
        ArgumentOutOfRangeException.ThrowIfNegative(correctCount);
        ArgumentOutOfRangeException.ThrowIfLessThanOrEqual(totalQuestions, 0);
        if (correctCount == 0)
        {
            band = 0m;
            return true;
        }

        var fraction = (decimal)correctCount / totalQuestions;
        foreach (var (minFraction, value) in Thresholds)
        {
            if (fraction >= minFraction)
            {
                band = value;
                return true;
            }
        }

        // Any correct answer is worth at least the lowest band on the provisional scale.
        band = Thresholds[^1].Band;
        return true;
    }
}

public static class ScoringBandVersions
{
    public const int ConversionV1 = 1;
}
