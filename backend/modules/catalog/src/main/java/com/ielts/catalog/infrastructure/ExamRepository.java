package com.ielts.catalog.infrastructure;

import com.ielts.catalog.domain.Exam;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExamRepository extends JpaRepository<Exam, UUID> {

    Optional<Exam> findByCode(String code);
}
