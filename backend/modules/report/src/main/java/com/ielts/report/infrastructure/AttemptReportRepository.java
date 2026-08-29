package com.ielts.report.infrastructure;

import com.ielts.report.domain.AttemptReport;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AttemptReportRepository extends JpaRepository<AttemptReport, UUID> {
}
