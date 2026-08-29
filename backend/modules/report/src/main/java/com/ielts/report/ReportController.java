package com.ielts.report;

import com.ielts.report.domain.ReportPdfJob;
import com.ielts.report.domain.ReportPdfJobStatus;
import com.ielts.report.infrastructure.ReportService;
import com.ielts.report.infrastructure.ReportViews.AttemptReportResponse;
import com.ielts.report.infrastructure.ReportViews.PdfJobView;
import java.net.URI;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** The candidate's score report, and the PDF of it. */
@RestController
public class ReportController {

    public record ReportStatus(String status) {
    }

    public record ErrorResponse(String error) {
    }

    public record NotReadyResponse(String error, String status) {
    }

    private final ReportService reports;

    public ReportController(ReportService reports) {
        this.reports = reports;
    }

    @GetMapping("/api/reports/status")
    public ResponseEntity<ReportStatus> status() {
        return ResponseEntity.ok(new ReportStatus("report-module-ready"));
    }

    @GetMapping("/api/reports/attempts/{attemptId}")
    public ResponseEntity<AttemptReportResponse> report(@PathVariable UUID attemptId) {
        return reports.getReport(attemptId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/api/reports/attempts/{attemptId}/pdf")
    public ResponseEntity<?> enqueuePdf(@PathVariable UUID attemptId) {
        Optional<ReportPdfJob> job = reports.enqueuePdfJob(attemptId);
        if (job.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(new ErrorResponse("No graded report exists for this attempt."));
        }

        return ResponseEntity.accepted()
                .location(URI.create("/api/reports/pdf/" + job.get().getId()))
                .body(toJobView(job.get()));
    }

    @GetMapping("/api/reports/pdf/{jobId}")
    public ResponseEntity<PdfJobView> pdfJob(@PathVariable UUID jobId) {
        return reports.getPdfJob(jobId)
                .map(job -> ResponseEntity.ok(toJobView(job)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/api/reports/pdf/{jobId}/file")
    public ResponseEntity<?> pdfFile(@PathVariable UUID jobId) {
        Optional<ReportPdfJob> found = reports.getPdfJob(jobId);
        if (found.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        ReportPdfJob job = found.get();
        if (job.getStatus() != ReportPdfJobStatus.COMPLETED || job.getPdf() == null || job.getPdf().length == 0) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new NotReadyResponse("The PDF for this job is not ready.", job.getStatus().displayName()));
        }

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"ielts-report-" + job.getAttemptId() + ".pdf\"")
                .body(job.getPdf());
    }

    private static PdfJobView toJobView(ReportPdfJob job) {
        return new PdfJobView(
                job.getId(),
                job.getAttemptId(),
                job.getStatus().displayName(),
                job.getCreatedAtUtc(),
                job.getCompletedAtUtc(),
                job.getError());
    }
}
