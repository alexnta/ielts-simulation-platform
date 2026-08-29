package com.ielts.outbox;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Wakes a dispatcher the moment its module writes to the outbox, instead of
 * leaving the event to wait out the idle poll. Polling remains the guarantee — a
 * missed signal only means the event waits for the next poll — so this is a
 * latency optimisation, never a correctness one.
 */
@Component
public class OutboxSignal {

    private final ConcurrentHashMap<String, Semaphore> gates = new ConcurrentHashMap<>();

    /**
     * Signals once the writing transaction has committed. Signalling earlier would
     * wake the dispatcher onto rows it cannot see yet.
     */
    public void notifyAfterCommit(String storeKey) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            signal(storeKey);
            return;
        }

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                signal(storeKey);
            }
        });
    }

    void signal(String storeKey) {
        Semaphore gate = gate(storeKey);
        // One pending wake-up is enough: a single poll drains everything due.
        if (gate.availablePermits() == 0) {
            gate.release();
        }
    }

    boolean await(String storeKey, java.time.Duration timeout) throws InterruptedException {
        return gate(storeKey).tryAcquire(timeout.toMillis(), TimeUnit.MILLISECONDS);
    }

    private Semaphore gate(String storeKey) {
        return gates.computeIfAbsent(storeKey, key -> new Semaphore(0));
    }
}
