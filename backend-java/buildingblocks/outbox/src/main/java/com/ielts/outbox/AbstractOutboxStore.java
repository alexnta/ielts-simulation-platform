package com.ielts.outbox;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.repository.CrudRepository;
import org.springframework.transaction.annotation.Transactional;

/**
 * The shared half of a module's outbox store: which rows are due, and what to do
 * once one has been dispatched. A module supplies its own repository.
 */
public abstract class AbstractOutboxStore<T extends AbstractOutboxMessage> implements OutboxStore {

    /** A repository over one module's outbox rows. */
    public interface OutboxRepository<T> extends CrudRepository<T, UUID> {

        List<T> findDue(OffsetDateTime now, Limit limit);
    }

    private final OutboxRepository<T> repository;

    protected AbstractOutboxStore(OutboxRepository<T> repository) {
        this.repository = repository;
    }

    @Override
    @Transactional(readOnly = true)
    public List<PendingOutboxMessage> getPending(int batchSize) {
        return repository.findDue(OffsetDateTime.now(ZoneOffset.UTC), Limit.of(batchSize)).stream()
                .map(AbstractOutboxMessage::toPending)
                .toList();
    }

    @Override
    @Transactional
    public void markProcessed(UUID eventId) {
        T message = repository.findById(eventId).orElseThrow();
        message.markProcessed(OffsetDateTime.now(ZoneOffset.UTC));
        repository.save(message);
    }

    @Override
    @Transactional
    public void markFailed(UUID eventId, String errorMessage, Duration retryDelay, boolean deadLetter) {
        T message = repository.findById(eventId).orElseThrow();
        message.markFailed(OffsetDateTime.now(ZoneOffset.UTC), errorMessage, retryDelay, deadLetter);
        repository.save(message);
    }
}
