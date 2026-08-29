package com.ielts.scoring.infrastructure;

import com.ielts.scoring.domain.WritingMarkingStatus;
import com.ielts.scoring.domain.WritingSubmission;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WritingSubmissionRepository extends JpaRepository<WritingSubmission, UUID> {

    List<WritingSubmission> findByAttemptId(UUID attemptId);

    List<WritingSubmission> findAllByOrderByStatusAscSubmittedAtUtcAsc();

    List<WritingSubmission> findByStatusOrderBySubmittedAtUtcAsc(WritingMarkingStatus status);
}
