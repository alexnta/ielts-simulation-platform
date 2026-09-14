package com.ielts.report;

import com.ielts.contracts.AdminPolicies;
import com.ielts.contracts.AdminPrincipal;
import com.ielts.contracts.AttemptAccessPolicy;
import com.ielts.contracts.AttemptCandidateDirectory;
import com.ielts.contracts.CandidatePrincipal;
import com.ielts.contracts.ClassroomMembership;
import com.ielts.contracts.ClassroomAccess;
import com.ielts.contracts.ClassActor;
import com.ielts.report.domain.ReportPdfJob;
import com.ielts.report.domain.ReportPdfJobStatus;
import com.ielts.report.infrastructure.ReportService;
import com.ielts.report.infrastructure.ReportViews.AttemptReportResponse;
import com.ielts.report.infrastructure.ReportViews.PdfJobView;
import java.net.URI;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The candidate's score report, and the PDF of it.
 *
 * <p>A report is as private as the attempt behind it. Whether a caller may see
 * one is Attempt's question to answer — it is the module that knows whose the
 * attempt is — so it is asked rather than answered again here.
 */
@RestController
public class ReportController {

    public record ReportStatus(String status) {
    }

    public record ErrorResponse(String error) {
    }

    public record NotReadyResponse(String error, String status) {
    }

    private final ReportService reports;
    private final AttemptAccessPolicy attemptAccess;
    private final AttemptCandidateDirectory attemptCandidates;
    private final ClassroomMembership classrooms;
    private final ClassroomAccess workspace;

    public ReportController(
            ReportService reports,
            AttemptAccessPolicy attemptAccess,
            AttemptCandidateDirectory attemptCandidates,
            ClassroomMembership classrooms, ClassroomAccess workspace) {
        this.reports = reports;
        this.attemptAccess = attemptAccess;
        this.attemptCandidates = attemptCandidates;
        this.classrooms = classrooms;
        this.workspace = workspace;
    }

    /**
     * Someone else's result reads as absent, not as forbidden.
     *
     * <p>Staff are the exception, and deliberately so: a marker giving an essay a
     * band needs to see the Reading and Listening beside it, and until this
     * existed the console could show them the paper but not the result of the
     * sitting it belonged to. Marking is editorial work, so the same two roles
     * that may edit content may read a report.
     *
     * <p>A teacher is a narrower exception and not the same one. Admin and Editor
     * are roles the whole deployment trusts; a teacher is trusted with their own
     * students, so the question asked for them is relational — is the person who
     * sat this paper in one of my classes — and it is Classroom's to answer.
     * Getting this wrong in the permissive direction hands one teacher every
     * other teacher's class, which is why a teacher whose class list is empty
     * sees nothing rather than everything.
     */
    private boolean mayNotSee(UUID attemptId, Authentication authentication) {
        Object principal = authentication == null ? null : authentication.getPrincipal();
        if (principal instanceof AdminPrincipal staff) {
            if (AdminPolicies.ADMIN.equals(staff.role()) || AdminPolicies.EDITOR.equals(staff.role())) {
                return false;
            }
            if (AdminPolicies.TEACHER.equals(staff.role())) {
                UUID student = attemptCandidates
                        .candidateIdsByAttempt(List.of(attemptId))
                        .get(attemptId);
                // A walk-in sitting belongs to nobody, so it is in nobody's class
                // and no teacher may open it.
                return student == null || !classrooms.teaches(staff.userId(), student);
            }
            return true;
        }

        UUID caller = principal instanceof CandidatePrincipal candidate ? candidate.candidateId() : null;
        if (attemptAccess.mayAccess(attemptId, caller)) return false;
        ClassActor actor = ClassActor.fromPrincipal(principal);
        return actor == null || !workspace.reviewableAttempts(actor).contains(attemptId);
    }

    @GetMapping("/api/reports/status")
    public ResponseEntity<ReportStatus> status() {
        return ResponseEntity.ok(new ReportStatus("report-module-ready"));
    }

    @GetMapping("/api/reports/attempts/{attemptId}")
    public ResponseEntity<AttemptReportResponse> report(
            @PathVariable UUID attemptId, Authentication authentication) {
        if (mayNotSee(attemptId, authentication)) {
            return ResponseEntity.notFound().build();
        }

        return reports.getReport(attemptId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/api/reports/attempts/{attemptId}/pdf")
    public ResponseEntity<?> enqueuePdf(@PathVariable UUID attemptId, Authentication authentication) {
        if (mayNotSee(attemptId, authentication)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(new ErrorResponse("No graded report exists for this attempt."));
        }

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
    public ResponseEntity<PdfJobView> pdfJob(@PathVariable UUID jobId, Authentication authentication) {
        return reports.getPdfJob(jobId)
                .filter(job -> !mayNotSee(job.getAttemptId(), authentication))
                .map(job -> ResponseEntity.ok(toJobView(job)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/api/reports/pdf/{jobId}/file")
    public ResponseEntity<?> pdfFile(@PathVariable UUID jobId, Authentication authentication) {
        Optional<ReportPdfJob> found = reports.getPdfJob(jobId);
        if (found.isEmpty() || mayNotSee(found.get().getAttemptId(), authentication)) {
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
