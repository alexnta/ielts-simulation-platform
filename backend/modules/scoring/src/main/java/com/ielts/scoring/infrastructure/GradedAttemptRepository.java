package com.ielts.scoring.infrastructure;

import com.ielts.scoring.domain.GradedAttempt;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GradedAttemptRepository extends JpaRepository<GradedAttempt, UUID> {
}
