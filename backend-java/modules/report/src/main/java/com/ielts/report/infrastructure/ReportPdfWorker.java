package com.ielts.report.infrastructure;

import com.ielts.contracts.PlatformJson;
import com.ielts.contracts.ScoringContracts.GradedAttemptResultV1;
import com.ielts.contracts.ScoringContracts.GradedQuestionOutcomeV1;
import com.ielts.report.domain.AttemptReport;
import com.ielts.report.domain.ReportPdfJob;
import com.ielts.report.infrastructure.ReportPdfWriter.PdfBlock;
import com.ielts.report.infrastructure.ReportPdfWriter.ReportPdfDocument;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Renders queued score reports, one job at a time. */
@Component
public class ReportPdfWorker implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(ReportPdfWorker.class);
    private static final DateTimeFormatter GRADED_ON =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT);
    private static final DecimalFormat ONE_DECIMAL =
            new DecimalFormat("0.0", DecimalFormatSymbols.getInstance(Locale.ROOT));

    private final ReportPdfJobRepository pdfJobs;
    private final AttemptReportRepository reports;
    /**
     * Cleared as soon as shutdown begins, so a poll does not start against a
     * connection pool that is closing and then sit out the connection timeout.
     */
    private volatile boolean running;

    public ReportPdfWorker(ReportPdfJobRepository pdfJobs, AttemptReportRepository reports) {
        this.pdfJobs = pdfJobs;
        this.reports = reports;
    }

    @Override
    public void start() {
        running = true;
    }

    @Override
    public void stop() {
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Scheduled(fixedDelayString = "PT2S")
    public void poll() {
        if (!running) {
            return;
        }

        try {
            processNextJob();
        } catch (Exception exception) {
            log.error("Report PDF worker poll failed.", exception);
        }
    }

    @Transactional
    void processNextJob() {
        Optional<ReportPdfJob> claimed = pdfJobs.claimNextPending();
        if (claimed.isEmpty()) {
            return;
        }

        ReportPdfJob job = claimed.get();
        job.start(OffsetDateTime.now(ZoneOffset.UTC));

        try {
            Optional<AttemptReport> report = reports.findById(job.getAttemptId());
            if (report.isEmpty()) {
                job.fail(OffsetDateTime.now(ZoneOffset.UTC),
                        "No graded report exists for attempt " + job.getAttemptId() + ".");
                pdfJobs.save(job);
                return;
            }

            GradedAttemptResultV1 graded =
                    PlatformJson.MAPPER.readValue(report.get().getResultJson(), GradedAttemptResultV1.class);
            if (graded == null) {
                throw new IllegalStateException("Graded result JSON is invalid.");
            }

            job.complete(OffsetDateTime.now(ZoneOffset.UTC), ReportPdfWriter.write(buildDocument(graded)));
            pdfJobs.save(job);
            log.info("Report PDF job {} completed for attempt {}.", job.getId(), job.getAttemptId());
        } catch (Exception exception) {
            log.error("Report PDF job {} failed.", job.getId(), exception);
            job.fail(OffsetDateTime.now(ZoneOffset.UTC), String.valueOf(exception.getMessage()));
            pdfJobs.save(job);
        }
    }

    static ReportPdfDocument buildDocument(GradedAttemptResultV1 graded) {
        List<PdfBlock> blocks = new ArrayList<>(List.of(
                PdfBlock.heading("IELTS Practice Score Report"),
                PdfBlock.label("Attempt: " + graded.attemptId()),
                PdfBlock.label("Section: " + graded.sectionType()),
                PdfBlock.label("Exam version: " + graded.examVersionId()),
                PdfBlock.label("Submitted and graded on: "
                        + GRADED_ON.format(graded.gradedAtUtc().withOffsetSameInstant(ZoneOffset.UTC)) + " UTC"),
                PdfBlock.subheading("Scores"),
                PdfBlock.label("Correct answers: " + graded.correctCount() + " of "
                        + graded.objectiveQuestionCount() + " objective questions"),
                PdfBlock.label("Questions answered: " + graded.answeredCount())));

        BigDecimal band = graded.band();
        if (band != null) {
            blocks.add(PdfBlock.label("Band: " + ONE_DECIMAL.format(band)));
            if (graded.isBandProvisional()) {
                blocks.add(PdfBlock.label("Band conversion version " + graded.bandConversionVersion()
                        + " is provisional practice feedback, not an official IELTS result."));
            }
        } else {
            blocks.add(PdfBlock.label("Band: pending manual evaluation."));
        }

        blocks.add(PdfBlock.subheading("Question outcomes"));
        for (GradedQuestionOutcomeV1 question : graded.questions()) {
            String status = switch (question.outcome()) {
                case "Correct" -> "correct";
                case "Incorrect" -> "incorrect";
                case "PendingManual" -> "pending manual evaluation";
                default -> "not answered";
            };
            blocks.add(PdfBlock.row("Question " + question.number() + " (" + question.type() + "): " + status));
        }

        return new ReportPdfDocument(blocks);
    }
}
