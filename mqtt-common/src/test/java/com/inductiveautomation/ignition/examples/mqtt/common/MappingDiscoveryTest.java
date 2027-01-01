package com.inductiveautomation.ignition.examples.mqtt.common;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class MappingDiscoveryTest {
    @Test
    void retriesOnlyMissingMappingsAndStopsAfterRecovery() throws Exception {
        List<String> attempts = new ArrayList<>();
        CountDownLatch updates = new CountDownLatch(2);
        try (var discovery = new MappingDiscovery<>(List.of("ready", "missing"), mapping -> {
            boolean available = mapping.equals("ready") || attempts.contains(mapping);
            attempts.add(mapping);
            return available;
        }, updates::countDown)) {
            discovery.start();
            assertEquals(1, discovery.remaining());
            assertTrue(updates.await(8, TimeUnit.SECONDS));
            assertEquals(0, discovery.remaining());
            assertEquals(List.of("ready", "missing", "missing"), attempts);
        }
    }

    @Test
    void shutdownPreventsFurtherAttempts() {
        AtomicInteger attempts = new AtomicInteger();
        var discovery = new MappingDiscovery<>(List.of("offline"), mapping -> {
            attempts.incrementAndGet();
            return false;
        }, () -> fail("No tags were found"));
        discovery.start();
        discovery.close();
        discovery.start();
        assertEquals(1, attempts.get());
    }
}
