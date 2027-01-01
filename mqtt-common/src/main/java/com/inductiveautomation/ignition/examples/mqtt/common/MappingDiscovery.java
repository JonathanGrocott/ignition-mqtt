package com.inductiveautomation.ignition.examples.mqtt.common;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/** One discovery cycle per configuration. A ready mapping is never subscribed twice. */
public final class MappingDiscovery<M> implements AutoCloseable {
    private final List<M> pending;
    private final Predicate<M> subscribe;
    private final Runnable onAdded;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread thread = new Thread(r, "mqtt-tag-discovery");
        thread.setDaemon(true);
        return thread;
    });
    private volatile int remaining;
    private int delaySeconds = 2;

    public MappingDiscovery(List<M> mappings, Predicate<M> subscribe, Runnable onAdded) {
        pending = new ArrayList<>(mappings);
        remaining = pending.size();
        this.subscribe = subscribe;
        this.onAdded = onAdded;
    }

    public int remaining() {
        return remaining;
    }

    public synchronized void start() {
        if (worker.isShutdown()) return;
        boolean added = pending.removeIf(subscribe);
        remaining = pending.size();
        if (remaining == 0) {
            worker.shutdown();
        } else {
            worker.schedule(this::start, delaySeconds, TimeUnit.SECONDS);
            delaySeconds = Math.min(30, delaySeconds * 2);
        }
        if (added) onAdded.run();
    }

    @Override
    public synchronized void close() {
        worker.shutdownNow();
    }
}
