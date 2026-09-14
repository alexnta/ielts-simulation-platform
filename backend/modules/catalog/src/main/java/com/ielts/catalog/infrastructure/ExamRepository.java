package com.ielts.catalog.infrastructure;

import com.ielts.catalog.domain.Exam;
import com.ielts.catalog.domain.ExamVisibility;
import com.ielts.catalog.domain.PublicRequestState;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ExamRepository extends JpaRepository<Exam, UUID> {

    Optional<Exam> findByCode(String code);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Exam e where e.id = :id")
    Optional<Exam> findByIdForUpdate(@Param("id") UUID id);

    Optional<Exam> findByCodeAndVisibility(String code, ExamVisibility visibility);

    List<Exam> findByOwningClassIdOrderByCode(UUID owningClassId);

    List<Exam> findByPublicRequestStateOrderByCode(PublicRequestState publicRequestState);
}
