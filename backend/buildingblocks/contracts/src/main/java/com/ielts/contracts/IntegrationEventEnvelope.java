package com.ielts.contracts;

import java.time.OffsetDateTime;
import java.util.UUID;

/** One outbox row on its way to a consumer. */
public record IntegrationEventEnvelope(
        UUID eventId,
        String eventType,
        int schemaVersion,
        OffsetDateTime occurredAtUtc,
        String correlationId,
        String causationId,
        UUID aggregateId,
        String payloadJson) {
}
