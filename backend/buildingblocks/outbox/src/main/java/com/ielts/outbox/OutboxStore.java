package com.ielts.outbox;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/**
 * A module's own outbox table. Each module implements this against its own
 * schema, so the write that produces an event and the event itself commit
 * together and no module reaches into another's tables.
 */
public interface OutboxStore {

    /** Identifies this store, and the dispatcher that drains it. */
    String storeKey();

    List<PendingOutboxMessage> getPending(int batchSize);

    void markProcessed(UUID eventId);

    void markFailed(UUID eventId, String errorMessage, Duration retryDelay, boolean deadLetter);
}
