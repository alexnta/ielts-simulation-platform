package com.ielts.attempt.domain;

import com.ielts.outbox.AbstractOutboxMessage;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "outbox_messages", schema = "attempt")
public class AttemptOutboxMessage extends AbstractOutboxMessage {

    protected AttemptOutboxMessage() {
    }

    public AttemptOutboxMessage(
            UUID id,
            String eventType,
            int schemaVersion,
            UUID aggregateId,
            OffsetDateTime occurredAtUtc,
            String payloadJson,
            String correlationId,
            String causationId) {
        super(id, eventType, schemaVersion, aggregateId, occurredAtUtc, payloadJson, correlationId, causationId);
    }
}
