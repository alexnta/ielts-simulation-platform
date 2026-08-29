package com.ielts.attempt.infrastructure;

import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Sweeps the buffer for attempts nobody has flushed, so nothing sits there forever. */
@Component
public class AttemptBufferFlushWorker implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(AttemptBufferFlushWorker.class);

    private final AttemptRedisBuffer buffer;
    private final AttemptBufferFlusher flusher;
    /** Cleared when shutdown begins, so no sweep starts against a closing pool. */
    private volatile boolean running;

    public AttemptBufferFlushWorker(AttemptRedisBuffer buffer, AttemptBufferFlusher flusher) {
        this.buffer = buffer;
        this.flusher = flusher;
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
            if (!buffer.isAvailable()) {
                return;
            }

            List<UUID> attemptIds = buffer.getBufferedAttemptIds();
            for (UUID attemptId : attemptIds) {
                if (flusher.flushAttempt(attemptId)) {
                    log.debug("Attempt {} buffer flushed to PostgreSQL.", attemptId);
                }
            }
        } catch (Exception exception) {
            log.error("Attempt buffer flush poll failed.", exception);
        }
    }
}
