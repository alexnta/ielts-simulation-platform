package com.ielts.scoring.domain;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.List;
import java.util.Optional;

/**
 * Versioned raw-to-band conversion. The V1 thresholds are a provisional
 * approximation of the published Academic Reading/Listening scale, expressed as
 * a fraction of correct answers. They are <em>not</em> an official IELTS
 * conversion and must not be presented as one.
 */
public final class BandConversionTable {

    public static final int CONVERSION_V1 = 1;

    private record Threshold(BigDecimal minFraction, BigDecimal band) {
    }

    public static final BandConversionTable V1 = new BandConversionTable(CONVERSION_V1, true, List.of(
            new Threshold(new BigDecimal("0.975"), new BigDecimal("9.0")),
            new Threshold(new BigDecimal("0.925"), new BigDecimal("8.5")),
            new Threshold(new BigDecimal("0.875"), new BigDecimal("8.0")),
            new Threshold(new BigDecimal("0.825"), new BigDecimal("7.5")),
            new Threshold(new BigDecimal("0.750"), new BigDecimal("7.0")),
            new Threshold(new BigDecimal("0.675"), new BigDecimal("6.5")),
            new Threshold(new BigDecimal("0.575"), new BigDecimal("6.0")),
            new Threshold(new BigDecimal("0.475"), new BigDecimal("5.5")),
            new Threshold(new BigDecimal("0.375"), new BigDecimal("5.0")),
            new Threshold(new BigDecimal("0.325"), new BigDecimal("4.5")),
            new Threshold(new BigDecimal("0.250"), new BigDecimal("4.0")),
            new Threshold(new BigDecimal("0.200"), new BigDecimal("3.5")),
            new Threshold(new BigDecimal("0.150"), new BigDecimal("3.0")),
            new Threshold(new BigDecimal("0.100"), new BigDecimal("2.5"))));

    private final int version;
    private final boolean provisional;
    private final List<Threshold> thresholds;

    private BandConversionTable(int version, boolean provisional, List<Threshold> thresholds) {
        this.version = version;
        this.provisional = provisional;
        this.thresholds = thresholds;
    }

    public int version() {
        return version;
    }

    public boolean isProvisional() {
        return provisional;
    }

    public Optional<BigDecimal> convert(int correctCount, int totalQuestions) {
        if (correctCount < 0) {
            throw new IllegalArgumentException("correctCount must not be negative");
        }
        if (totalQuestions <= 0) {
            throw new IllegalArgumentException("totalQuestions must be positive");
        }

        if (correctCount == 0) {
            return Optional.of(new BigDecimal("0"));
        }

        BigDecimal fraction = new BigDecimal(correctCount).divide(new BigDecimal(totalQuestions), MathContext.DECIMAL128);
        for (Threshold threshold : thresholds) {
            if (fraction.compareTo(threshold.minFraction()) >= 0) {
                return Optional.of(threshold.band());
            }
        }

        // Any correct answer is worth at least the lowest band on this scale.
        return Optional.of(thresholds.get(thresholds.size() - 1).band());
    }
}
