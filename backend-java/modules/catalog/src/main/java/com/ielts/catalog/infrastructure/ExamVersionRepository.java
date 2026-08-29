package com.ielts.catalog.infrastructure;

import com.ielts.catalog.domain.ExamVersion;
import com.ielts.catalog.domain.ExamVersionStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExamVersionRepository extends JpaRepository<ExamVersion, UUID> {

    List<ExamVersion> findByStatus(ExamVersionStatus status);

    Optional<ExamVersion> findByIdAndExamIdAndStatus(UUID id, UUID examId, ExamVersionStatus status);

    Optional<ExamVersion> findByIdAndExamId(UUID id, UUID examId);

    long countByExamIdAndIdNot(UUID examId, UUID id);
}
