package com.ielts.contracts;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * What an attempt was marked, for a screen that lists many of them.
 *
 * <p>Owned by Report, which builds the read model this comes from. It carries
 * the band and the counts behind it and nothing else: not the per-question
 * outcomes, and never an answer key. A register that showed a class which
 * questions each student got wrong would be a different feature with a
 * different decision behind it.
 */
public interface AttemptBandDirectory {

    /**
     * The headline of one report. {@code band} is null while a paper with
     * Writing in it is still waiting for a marker — the objective counts are
     * already final at that point, which is why they are not null with it.
     */
    record AttemptBand(
            UUID attemptId,
            BigDecimal band,
            boolean provisional,
            int correctCount,
            int objectiveQuestionCount) {
    }

    /** Attempts with no report yet are absent rather than mapped to a zero. */
    Map<UUID, AttemptBand> bandsByAttempt(Collection<UUID> attemptIds);
}
