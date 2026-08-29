package com.ielts.contracts;

/**
 * A module's handler for one event type. Modules never call each other; they
 * publish through their own outbox and consume here.
 */
public interface IntegrationEventConsumer {

    String eventType();

    IntegrationEventConsumptionResult consume(IntegrationEventEnvelope envelope);
}
