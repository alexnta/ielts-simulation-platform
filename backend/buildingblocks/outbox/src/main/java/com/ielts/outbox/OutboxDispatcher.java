package com.ielts.outbox;

import com.ielts.contracts.IntegrationEventConsumer;
import com.ielts.contracts.IntegrationEventConsumptionResult;
import com.ielts.contracts.IntegrationEventEnvelope;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Drains one module's outbox. Runs on its own thread so a slow consumer in one
 * module cannot hold up another's events.
 */
class OutboxDispatcher implements Runnable {

    private static final Logger log = LoggerFactory.getLogger(OutboxDispatcher.class);
    private static final Duration MAX_RETRY_DELAY = Duration.ofMinutes(5);
    private static final int MAX_ERROR_LENGTH = 2000;

    private final OutboxStore store;
    private final List<IntegrationEventConsumer> consumers;
    private final OutboxSignal signal;
    private final OutboxDispatcherProperties properties;

    /**
     * Counted because this is the failure nobody sees. A dispatch that stops
     * working raises no error a candidate could notice: their paper is
     * submitted, the result page simply never fills in, and the log line saying
     * why is one of thousands. The counter is what an alert can watch.
     */
    private final Counter dispatched;
    private final Counter failures;
    private final Counter deadLettered;

    private volatile boolean running = true;

    OutboxDispatcher(
            OutboxStore store,
            List<IntegrationEventConsumer> consumers,
            OutboxSignal signal,
            OutboxDispatcherProperties properties,
            MeterRegistry meters) {
        this.store = store;
        this.consumers = consumers;
        this.signal = signal;
        this.properties = properties;
        this.dispatched = Counter.builder("ielts.outbox.dispatched")
                .description("Outbox messages handed to every registered consumer successfully.")
                .tag("store", store.storeKey())
                .register(meters);
        this.failures = Counter.builder("ielts.outbox.failures")
                .description("Outbox dispatch attempts that failed and will be retried.")
                .tag("store", store.storeKey())
                .register(meters);
        this.deadLettered = Counter.builder("ielts.outbox.dead.lettered")
                .description("Outbox messages that exhausted their attempts and stopped being retried.")
                .tag("store", store.storeKey())
                .register(meters);
    }

    void stop() {
        running = false;
        signal.signal(store.storeKey());
    }

    @Override
    public void run() {
        log.info("Outbox dispatcher {} started.", store.storeKey());
        while (running && !Thread.currentThread().isInterrupted()) {
            int dispatched = 0;
            try {
                dispatched = dispatchPending();
            } catch (Exception exception) {
                log.error("Outbox dispatcher {} poll failed.", store.storeKey(), exception);
            }

            try {
                if (dispatched > 0) {
                    // More may already be due, so come straight back rather than idling.
                    Thread.sleep(properties.getPollInterval().toMillis());
                } else {
                    // Nothing pending: sleep until a module writes, or the next idle poll.
                    signal.await(store.storeKey(), properties.getIdlePollInterval());
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        log.info("Outbox dispatcher {} stopped.", store.storeKey());
    }

    private int dispatchPending() {
        List<PendingOutboxMessage> messages = store.getPending(properties.getBatchSize());
        for (PendingOutboxMessage message : messages) {
            dispatch(message);
        }
        return messages.size();
    }

    private void dispatch(PendingOutboxMessage message) {
        IntegrationEventEnvelope envelope = new IntegrationEventEnvelope(
                message.eventId(),
                message.eventType(),
                message.schemaVersion(),
                message.occurredAtUtc(),
                isBlank(message.correlationId()) ? message.eventId().toString() : message.correlationId(),
                isBlank(message.causationId()) ? null : message.causationId(),
                message.aggregateId(),
                message.payloadJson());

        List<IntegrationEventConsumer> handlers = consumers.stream()
                .filter(consumer -> consumer.eventType().equals(message.eventType()))
                .toList();
        if (handlers.isEmpty()) {
            // Not a transient failure, but treated as one: a consumer may simply not
            // be deployed yet, and dropping the event would lose it for good.
            fail(message, "No consumer is registered for event type " + message.eventType() + ".");
            return;
        }

        try {
            for (IntegrationEventConsumer handler : handlers) {
                IntegrationEventConsumptionResult result = handler.consume(envelope);
                if (result != IntegrationEventConsumptionResult.HANDLED) {
                    fail(message, "Consumer " + handler.getClass().getSimpleName() + " requested retry.");
                    return;
                }
            }

            store.markProcessed(message.eventId());
            dispatched.increment();
            log.info("Outbox message {} ({}) dispatched to {} consumer(s).",
                    message.eventId(), message.eventType(), handlers.size());
        } catch (Exception exception) {
            log.error("Outbox message {} ({}) dispatch failed.", message.eventId(), message.eventType(), exception);
            fail(message, String.valueOf(exception.getMessage()));
        }
    }

    private void fail(PendingOutboxMessage message, String errorMessage) {
        boolean deadLetter = message.attempts() + 1 >= properties.getMaxAttempts();
        failures.increment();
        if (deadLetter) {
            deadLettered.increment();
        }
        Duration retryDelay = deadLetter ? Duration.ZERO : backoff(message.attempts());
        store.markFailed(message.eventId(), truncate(errorMessage), retryDelay, deadLetter);
        if (deadLetter) {
            log.error("Outbox message {} ({}) exceeded {} attempts and is dead-lettered: {}",
                    message.eventId(), message.eventType(), properties.getMaxAttempts(), errorMessage);
        }
    }

    private Duration backoff(int attempts) {
        long millis = properties.getBaseRetryDelay().toMillis() << Math.min(attempts, 10);
        return Duration.ofMillis(Math.min(millis, MAX_RETRY_DELAY.toMillis()));
    }

    /** Keeps the tail, which is where the cause usually is. */
    private static String truncate(String errorMessage) {
        return errorMessage.length() <= MAX_ERROR_LENGTH
                ? errorMessage
                : errorMessage.substring(errorMessage.length() - MAX_ERROR_LENGTH);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
