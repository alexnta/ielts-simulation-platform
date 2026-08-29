package com.ielts.scoring.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/**
 * Events already consumed. A redelivered event finds its id here and is skipped,
 * so an attempt is never graded twice off the same submission.
 */
@Entity
@Table(name = "inbox_messages", schema = "scoring")
public class ScoringInboxMessage implements Persistable<UUID> {

    @Transient
    private boolean newRecord;

    @Id
    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(name = "event_type", nullable = false, length = 200)
    private String eventType;

    @Column(name = "aggregate_id", nullable = false)
    private UUID aggregateId;

    @Column(name = "consumed_at_utc", nullable = false)
    private OffsetDateTime consumedAtUtc;

    protected ScoringInboxMessage() {
    }

    public ScoringInboxMessage(UUID eventId, String eventType, UUID aggregateId, OffsetDateTime consumedAtUtc) {
        this.eventId = eventId;
        this.newRecord = true;
        this.eventType = eventType;
        this.aggregateId = aggregateId;
        this.consumedAtUtc = consumedAtUtc;
    }

    @Override
    public UUID getId() {
        return eventId;
    }

    @Override
    public boolean isNew() {
        return newRecord;
    }

    @PostPersist
    @PostLoad
    void markNotNew() {
        this.newRecord = false;
    }
}
