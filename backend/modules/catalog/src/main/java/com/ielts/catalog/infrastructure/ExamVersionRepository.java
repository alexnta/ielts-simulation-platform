package com.ielts.catalog.infrastructure;

import com.ielts.catalog.domain.ExamVersion;
import com.ielts.catalog.domain.ExamVersionStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ExamVersionRepository extends JpaRepository<ExamVersion, UUID> {

    List<ExamVersion> findByStatus(ExamVersionStatus status);

    List<ExamVersion> findByStatusAndExamVisibility(ExamVersionStatus status, com.ielts.catalog.domain.ExamVisibility visibility);

    Optional<ExamVersion> findByIdAndExamIdAndStatus(UUID id, UUID examId, ExamVersionStatus status);

    Optional<ExamVersion> findByIdAndExamId(UUID id, UUID examId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select v from ExamVersion v where v.id = :id and v.examId = :examId")
    Optional<ExamVersion> findByIdAndExamIdForUpdate(@Param("id") UUID id, @Param("examId") UUID examId);

    long countByExamIdAndIdNot(UUID examId, UUID id);
}
