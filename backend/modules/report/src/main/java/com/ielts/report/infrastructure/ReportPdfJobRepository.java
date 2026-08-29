package com.ielts.report.infrastructure;

import com.ielts.report.domain.ReportPdfJob;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ReportPdfJobRepository extends JpaRepository<ReportPdfJob, UUID> {

    List<ReportPdfJob> findByAttemptIdOrderByCreatedAtUtcDesc(UUID attemptId);

    /**
     * Claims one pending job. SKIP LOCKED lets several workers drain the queue
     * without two of them rendering the same report.
     */
    @Query(value = """
            SELECT * FROM report.pdf_jobs
            WHERE status = 1
            ORDER BY created_at_utc
            LIMIT 1
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    Optional<ReportPdfJob> claimNextPending();
}
