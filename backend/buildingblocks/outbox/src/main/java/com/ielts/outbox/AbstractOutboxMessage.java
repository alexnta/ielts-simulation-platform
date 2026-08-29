package com.ielts.outbox;

import jakarta.persistence.Column;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Transient;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.domain.Persistable;

/**
 * One pending event, written in the same transaction as the change that caused
 * it. Every module's outbox table has this shape; only the schema differs.
 */
@MappedSuperclass
public abstract class AbstractOutboxMessage implements Persistable<UUID> {

    @Transient
    private boolean newRecord;

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "event_type", nullable = false, length = 200)
    private String eventType;

    @Column(name = "schema_version", nullable = false)
    private int schemaVersion;

    @Column(name = "aggregate_id", nullable = false)
    private UUID aggregateId;

    @Column(name = "occurred_at_utc", nullable = false)
    private OffsetDateTime occurredAtUtc;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload_json", nullable = false)
    private String payloadJson = "{}";

    @Column(name = "correlation_id", length = 64)
    private String correlationId;

    @Column(name = "causation_id", length = 64)
    private String causationId;

    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at_utc")
    private OffsetDateTime nextAttemptAtUtc;

    @Column(name = "last_error", length = 2000)
    private String lastError;

    @Column(name = "processed_at_utc")
    private OffsetDateTime processedAtUtc;

    protected AbstractOutboxMessage() {
    }

    protected AbstractOutboxMessage(
            UUID id,
            String eventType,
            int schemaVersion,
            UUID aggregateId,
            OffsetDateTime occurredAtUtc,
            String payloadJson,
            String correlationId,
            String causationId) {
        this.id = id;
        this.newRecord = true;
        this.eventType = eventType;
        this.schemaVersion = schemaVersion;
        this.aggregateId = aggregateId;
        this.occurredAtUtc = occurredAtUtc;
        this.payloadJson = payloadJson;
        this.correlationId = correlationId;
        this.causationId = causationId;
    }

    @Override
    public UUID getId() {
        return id;
    }

    public String getEventType() {
        return eventType;
    }

    public int getSchemaVersion() {
        return schemaVersion;
    }

    public UUID getAggregateId() {
        return aggregateId;
    }

    public OffsetDateTime getOccurredAtUtc() {
        return occurredAtUtc;
    }

    public String getPayloadJson() {
        return payloadJson;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public String getCausationId() {
        return causationId;
    }

    public int getAttempts() {
        return attempts;
    }

    public void markProcessed(OffsetDateTime now) {
        this.processedAtUtc = now;
        this.lastError = null;
    }

    /**
     * A dead-lettered message is marked processed so it stops being retried; the
     * error it carries is what a human reads to find out why.
     */
    public void markFailed(OffsetDateTime now, String error, Duration retryDelay, boolean deadLetter) {
        this.attempts++;
        this.lastError = error;
        if (deadLetter) {
            this.processedAtUtc = now;
            this.nextAttemptAtUtc = null;
            return;
        }

        this.nextAttemptAtUtc = now.plus(retryDelay);
    }

    public PendingOutboxMessage toPending() {
        return new PendingOutboxMessage(
                id, eventType, schemaVersion, aggregateId, occurredAtUtc, correlationId, causationId, attempts, payloadJson);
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
