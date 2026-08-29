package com.ielts.scoring.infrastructure;

import com.ielts.outbox.AbstractOutboxStore;
import com.ielts.scoring.domain.ScoringOutboxMessage;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ScoringOutboxRepository
        extends JpaRepository<ScoringOutboxMessage, UUID>,
                AbstractOutboxStore.OutboxRepository<ScoringOutboxMessage> {

    @Override
    @Query("""
            select m from ScoringOutboxMessage m
            where m.processedAtUtc is null
              and (m.nextAttemptAtUtc is null or m.nextAttemptAtUtc <= :now)
            order by m.occurredAtUtc
            """)
    List<ScoringOutboxMessage> findDue(@Param("now") OffsetDateTime now, Limit limit);

    boolean existsByAggregateIdAndEventType(UUID aggregateId, String eventType);
}
