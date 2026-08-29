package com.ielts.outbox;

import java.time.OffsetDateTime;
import java.util.UUID;

public record PendingOutboxMessage(
        UUID eventId,
        String eventType,
        int schemaVersion,
        UUID aggregateId,
        OffsetDateTime occurredAtUtc,
        String correlationId,
        String causationId,
        int attempts,
        String payloadJson) {
}
