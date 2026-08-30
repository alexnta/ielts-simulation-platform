package com.ielts.report.infrastructure;

import com.ielts.contracts.AttemptBandDirectory;
import com.ielts.report.domain.AttemptReport;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Report answering, for a class register, what a set of attempts came to.
 *
 * <p>The band and the counts behind it, and nothing else. A register that also
 * carried which questions each student got wrong would be showing a teacher the
 * inside of somebody's paper on a screen built to show a column of numbers, and
 * that is a different feature with a different decision behind it.
 */
@Service
public class AttemptBandDirectoryService implements AttemptBandDirectory {

    private final AttemptReportRepository reports;

    public AttemptBandDirectoryService(AttemptReportRepository reports) {
        this.reports = reports;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, AttemptBand> bandsByAttempt(Collection<UUID> attemptIds) {
        if (attemptIds == null || attemptIds.isEmpty()) {
            return Map.of();
        }

        Map<UUID, AttemptBand> byAttempt = new HashMap<>();
        for (AttemptReport report : reports.findAllById(attemptIds)) {
            // A null band is a real state, not missing data: a paper with Writing
            // in it has no band until a marker has given one, and the objective
            // counts beside it are already final.
            byAttempt.put(report.getId(), new AttemptBand(
                    report.getId(),
                    report.getBand(),
                    report.isBandProvisional(),
                    report.getCorrectCount(),
                    report.getObjectiveQuestionCount()));
        }
        return byAttempt;
    }
}
