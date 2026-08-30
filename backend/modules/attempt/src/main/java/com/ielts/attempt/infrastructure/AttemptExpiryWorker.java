package com.ielts.attempt.infrastructure;

import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Ends attempts whose time has run out.
 *
 * <p>Without this, running out of time — which is how most candidates finish a
 * section — produced nothing: the attempt was marked expired and simply stopped,
 * with no submission to grade and no score to show. The server owns the deadline,
 * so the server has to be what acts on it: a candidate who closed the laptop, lost
 * the network, or just sat there as the clock hit zero still gets their paper
 * marked from the answers accepted before the deadline.
 *
 * <p>Runs often, because a candidate is watching. Each attempt is sealed under its
 * own row lock, so a sweep can never race a submit that is already in flight.
 */
@Component
public class AttemptExpiryWorker implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(AttemptExpiryWorker.class);

    /** Bounds one sweep. A backlog is drained across polls rather than in one long transaction. */
    private static final int BATCH_SIZE = 100;

    private final AttemptService attempts;
    /** Cleared when shutdown begins, so no sweep starts against a closing pool. */
    private volatile boolean running;

    public AttemptExpiryWorker(AttemptService attempts) {
        this.attempts = attempts;
    }

    @Override
    public void start() {
        running = true;
    }

    @Override
    public void stop() {
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Scheduled(fixedDelayString = "PT2S")
    public void poll() {
        if (!running) {
            return;
        }

        try {
            List<UUID> expired = attempts.findSealableExpired(BATCH_SIZE);
            for (UUID attemptId : expired) {
                if (!running) {
                    return;
                }

                try {
                    if (attempts.sealExpiredAttempt(attemptId)) {
                        log.info("Attempt {} ran out of time and was submitted for marking.", attemptId);
                    }
                } catch (Exception exception) {
                    // One attempt failing must not stop the rest of the sweep: the row
                    // still has no submission, so the next poll tries it again.
                    log.error("Attempt {} could not be sealed after expiry.", attemptId, exception);
                }
            }
        } catch (Exception exception) {
            log.error("Attempt expiry sweep failed.", exception);
        }
    }
}
