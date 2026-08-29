package com.ielts.attempt.infrastructure;

import com.ielts.attempt.domain.AttemptOutboxMessage;
import com.ielts.outbox.AbstractOutboxStore;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AttemptOutboxRepository
        extends JpaRepository<AttemptOutboxMessage, UUID>,
                AbstractOutboxStore.OutboxRepository<AttemptOutboxMessage> {

    @Override
    @Query("""
            select m from AttemptOutboxMessage m
            where m.processedAtUtc is null
              and (m.nextAttemptAtUtc is null or m.nextAttemptAtUtc <= :now)
            order by m.occurredAtUtc
            """)
    List<AttemptOutboxMessage> findDue(@Param("now") OffsetDateTime now, Limit limit);
}
