package com.ielts.outbox;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ielts.outbox")
public class OutboxDispatcherProperties {

    /** Delay after a poll that found work; more may already be due. */
    private Duration pollInterval = Duration.ofMillis(250);

    /** Backstop when nothing is pending; a write signals the dispatcher sooner. */
    private Duration idlePollInterval = Duration.ofSeconds(5);

    private int batchSize = 20;

    private int maxAttempts = 5;

    private Duration baseRetryDelay = Duration.ofSeconds(5);

    public Duration getPollInterval() {
        return pollInterval;
    }

    public void setPollInterval(Duration pollInterval) {
        this.pollInterval = pollInterval;
    }

    public Duration getIdlePollInterval() {
        return idlePollInterval;
    }

    public void setIdlePollInterval(Duration idlePollInterval) {
        this.idlePollInterval = idlePollInterval;
    }

    public int getBatchSize() {
        return batchSize;
    }

    public void setBatchSize(int batchSize) {
        this.batchSize = batchSize;
    }

    public int getMaxAttempts() {
        return maxAttempts;
    }

    public void setMaxAttempts(int maxAttempts) {
        this.maxAttempts = maxAttempts;
    }

    public Duration getBaseRetryDelay() {
        return baseRetryDelay;
    }

    public void setBaseRetryDelay(Duration baseRetryDelay) {
        this.baseRetryDelay = baseRetryDelay;
    }
}
