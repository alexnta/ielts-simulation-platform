package com.ielts.scoring.infrastructure;

import com.ielts.scoring.domain.WritingMarkingStatus;
import com.ielts.scoring.domain.WritingSubmission;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WritingSubmissionRepository extends JpaRepository<WritingSubmission, UUID> {

    List<WritingSubmission> findByAttemptId(UUID attemptId);

    /**
     * Every task of the given attempts. The marking queue matches on one task's
     * status but has to show the whole attempt, so it widens its match to the
     * attempts those tasks belong to and re-reads all of them.
     */
    List<WritingSubmission> findByAttemptIdIn(Collection<UUID> attemptIds);

    List<WritingSubmission> findAllByOrderByStatusAscSubmittedAtUtcAsc();

    List<WritingSubmission> findByStatusOrderBySubmittedAtUtcAsc(WritingMarkingStatus status);
}
