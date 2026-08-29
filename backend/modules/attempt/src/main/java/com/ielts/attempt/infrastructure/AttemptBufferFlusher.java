package com.ielts.attempt.infrastructure;

import com.ielts.attempt.domain.Attempt;
import com.ielts.attempt.domain.AttemptMutations.BufferedAttemptState;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Drains the write-behind buffer into PostgreSQL. Takes a short per-attempt lock,
 * applies each client's batch only when its sequence is newer than the persisted
 * one, and clears the buffer only after the write has committed — so a crash
 * mid-flush leaves the batch in Redis to be applied again, rather than losing it.
 */
@Component
public class AttemptBufferFlusher {

    private static final Logger log = LoggerFactory.getLogger(AttemptBufferFlusher.class);
    private static final Duration FLUSH_LAG_WARNING = Duration.ofMinutes(1);

    private final AttemptRepository attempts;
    private final AttemptRedisBuffer buffer;
    /** Explicit, because the flush below is called from another method of this class. */
    private final TransactionTemplate inTransaction;

    public AttemptBufferFlusher(
            AttemptRepository attempts, AttemptRedisBuffer buffer, TransactionTemplate inTransaction) {
        this.attempts = attempts;
        this.buffer = buffer;
        this.inTransaction = inTransaction;
    }

    public boolean flushAttempt(UUID attemptId) {
        if (!buffer.isAvailable()) {
            return false;
        }

        // Someone else holds the lock: their flush covers this attempt.
        if (!buffer.tryAcquireFlushLock(attemptId)) {
            return true;
        }

        try {
            BufferedAttemptState state = buffer.getLatestState(attemptId);
            if (state == null) {
                buffer.clear(attemptId);
                return true;
            }

            if (state.bufferedAtUtc() != null) {
                Duration lag = Duration.between(state.bufferedAtUtc(), OffsetDateTime.now(ZoneOffset.UTC));
                if (lag.compareTo(FLUSH_LAG_WARNING) > 0) {
                    log.warn("Attempt {} buffer lagged {} before flushing.", attemptId, lag);
                }
            }

            inTransaction.executeWithoutResult(status -> applyBufferedState(attemptId, state));
            buffer.clear(attemptId);
            return true;
        } finally {
            buffer.releaseFlushLock(attemptId);
        }
    }

    private void applyBufferedState(UUID attemptId, BufferedAttemptState state) {
        Optional<Attempt> attempt = attempts.findByIdForUpdate(attemptId);
        if (attempt.isPresent() && attempt.get().applyBufferedState(state)) {
            attempts.save(attempt.get());
        }
    }
}
