package com.ielts.report.infrastructure;

import com.ielts.contracts.PlatformJson;
import com.ielts.contracts.ScoringContracts.GradedAttemptResultV1;
import com.ielts.report.domain.AttemptReport;
import com.ielts.report.domain.ReportPdfJob;
import com.ielts.report.domain.ReportPdfJobStatus;
import com.ielts.report.infrastructure.ReportViews.AttemptReportResponse;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

@Service
public class ReportService {

    private final AttemptReportRepository reports;
    private final ReportPdfJobRepository pdfJobs;

    public ReportService(AttemptReportRepository reports, ReportPdfJobRepository pdfJobs) {
        this.reports = reports;
        this.pdfJobs = pdfJobs;
    }

    @Transactional(readOnly = true)
    public Optional<AttemptReportResponse> getReport(UUID attemptId) {
        Optional<AttemptReport> found = reports.findById(attemptId);
        if (found.isEmpty()) {
            return Optional.empty();
        }

        AttemptReport report = found.get();
        GradedAttemptResultV1 objective =
                PlatformJson.MAPPER.readValue(report.getResultJson(), GradedAttemptResultV1.class);
        if (objective == null) {
            return Optional.empty();
        }

        // Handed through as stored: it was written in the shape the response wants.
        JsonNode writing = report.getWritingMarkJson() == null || report.getWritingMarkJson().isBlank()
                ? null
                : PlatformJson.MAPPER.readTree(report.getWritingMarkJson());

        return Optional.of(new AttemptReportResponse(
                objective.schemaVersion(),
                objective.attemptId(),
                objective.examId(),
                objective.examVersionId(),
                objective.sectionType(),
                objective.contentHash(),
                objective.correctCount(),
                objective.objectiveQuestionCount(),
                objective.answeredCount(),
                objective.band(),
                objective.bandConversionVersion(),
                objective.isBandProvisional(),
                objective.answerEquivalenceVersion(),
                objective.gradedAtUtc(),
                objective.questions(),
                writing));
    }

    /**
     * One PDF per attempt at a time. A previous job that failed is replaced; one
     * still pending or already rendered is returned as it is.
     */
    @Transactional
    public Optional<ReportPdfJob> enqueuePdfJob(UUID attemptId) {
        if (!reports.existsById(attemptId)) {
            return Optional.empty();
        }

        List<ReportPdfJob> existing = pdfJobs.findByAttemptIdOrderByCreatedAtUtcDesc(attemptId);
        Optional<ReportPdfJob> active = existing.stream()
                .filter(job -> job.getStatus() != ReportPdfJobStatus.FAILED)
                .findFirst();
        if (active.isPresent()) {
            return active;
        }

        ReportPdfJob job = new ReportPdfJob(UUID.randomUUID(), attemptId, OffsetDateTime.now(ZoneOffset.UTC));
        pdfJobs.save(job);
        return Optional.of(job);
    }

    @Transactional(readOnly = true)
    public Optional<ReportPdfJob> getPdfJob(UUID jobId) {
        return pdfJobs.findById(jobId);
    }
}
