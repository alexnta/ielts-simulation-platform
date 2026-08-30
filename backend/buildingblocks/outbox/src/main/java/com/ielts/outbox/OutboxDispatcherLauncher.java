package com.ielts.outbox;

import com.ielts.contracts.IntegrationEventConsumer;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.ArrayList;
import java.util.List;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * Starts one dispatcher per module store. A module joins simply by publishing an
 * {@link OutboxStore} bean, so nothing central has to know the modules by name.
 */
@Component
public class OutboxDispatcherLauncher implements SmartLifecycle {

    private final List<OutboxStore> stores;
    private final List<IntegrationEventConsumer> consumers;
    private final OutboxSignal signal;
    private final OutboxDispatcherProperties properties;
    private final MeterRegistry meters;

    private final List<OutboxDispatcher> dispatchers = new ArrayList<>();
    private final List<Thread> threads = new ArrayList<>();
    private volatile boolean running;

    public OutboxDispatcherLauncher(
            List<OutboxStore> stores,
            List<IntegrationEventConsumer> consumers,
            OutboxSignal signal,
            OutboxDispatcherProperties properties,
            MeterRegistry meters) {
        this.stores = stores;
        this.consumers = consumers;
        this.signal = signal;
        this.properties = properties;
        this.meters = meters;
    }

    @Override
    public synchronized void start() {
        if (running) {
            return;
        }

        for (OutboxStore store : stores) {
            OutboxDispatcher dispatcher = new OutboxDispatcher(store, consumers, signal, properties, meters);
            Thread thread = new Thread(dispatcher, "outbox-" + store.storeKey());
            thread.setDaemon(true);
            dispatchers.add(dispatcher);
            threads.add(thread);
            thread.start();
        }

        running = true;
    }

    @Override
    public synchronized void stop() {
        running = false;
        dispatchers.forEach(OutboxDispatcher::stop);
        threads.forEach(Thread::interrupt);
        for (Thread thread : threads) {
            try {
                thread.join(2_000);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
        dispatchers.clear();
        threads.clear();
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
