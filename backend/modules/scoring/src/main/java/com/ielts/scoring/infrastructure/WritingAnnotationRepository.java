package com.ielts.scoring.infrastructure;

import com.ielts.scoring.domain.WritingAnnotation;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WritingAnnotationRepository extends JpaRepository<WritingAnnotation, UUID> {

    List<WritingAnnotation> findByWritingSubmissionIdOrderByCreatedAtAsc(UUID writingSubmissionId);

    List<WritingAnnotation> findByWritingSubmissionIdIn(Collection<UUID> writingSubmissionIds);
}
