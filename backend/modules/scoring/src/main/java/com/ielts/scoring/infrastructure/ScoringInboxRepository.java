package com.ielts.scoring.infrastructure;

import com.ielts.scoring.domain.ScoringInboxMessage;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ScoringInboxRepository extends JpaRepository<ScoringInboxMessage, UUID> {
}
