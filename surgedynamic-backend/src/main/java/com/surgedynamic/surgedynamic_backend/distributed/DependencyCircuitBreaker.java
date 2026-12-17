package com.surgedynamic.surgedynamic_backend.distributed;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

@Component
public class DependencyCircuitBreaker {

    public enum State { CLOSED, OPEN, HALF_OPEN }

    private volatile State state = State.CLOSED;
    private volatile long openedAtEpochMs = 0L;
    private final int failureThreshold = 3;
    private final long resetTimeoutMs = 15_000L;

    private final AtomicInteger consecutiveFailures = new AtomicInteger(0);
    private final AtomicLong totalRetries = new AtomicLong(0);
    private final AtomicLong degradedFallbacks = new AtomicLong(0);
    private final AtomicBoolean simulateRedisOutage = new AtomicBoolean(false);

    public void setSimulateOutage(boolean outage) {
        simulateRedisOutage.set(outage);
        if (!outage) {
            state = State.CLOSED;
            consecutiveFailures.set(0);
        }
    }

    public boolean isDegraded() {
        return simulateRedisOutage.get() || state == State.OPEN;
    }

    // F71 + F72 + F73: Circuit Breaker + Exponential Backoff + Graceful Degradation
    public <T> T executeWithResilience(Supplier<T> primaryOp, Supplier<T> degradedFallback) {
        if (simulateRedisOutage.get()) {
            recordFailure();
            degradedFallbacks.incrementAndGet();
            return degradedFallback.get();
        }

        if (state == State.OPEN) {
            if (System.currentTimeMillis() - openedAtEpochMs >= resetTimeoutMs) {
                state = State.HALF_OPEN;
            } else {
                degradedFallbacks.incrementAndGet();
                return degradedFallback.get();
            }
        }

        int maxAttempts = 3; // 1 initial + 2 retries with exponential backoff
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                T result = primaryOp.get();
                consecutiveFailures.set(0);
                state = State.CLOSED;
                return result;
            } catch (Exception ex) {
                if (attempt < maxAttempts) {
                    totalRetries.incrementAndGet();
                    long backoffMs = (10L * (1L << (attempt - 1))) + ThreadLocalRandom.current().nextLong(5);
                    try { Thread.sleep(backoffMs); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
                } else {
                    recordFailure();
                }
            }
        }
        degradedFallbacks.incrementAndGet();
        return degradedFallback.get();
    }

    private void recordFailure() {
        if (consecutiveFailures.incrementAndGet() >= failureThreshold && state != State.OPEN) {
            state = State.OPEN;
            openedAtEpochMs = System.currentTimeMillis();
        }
    }

    public Map<String, Object> getTelemetry() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("dependency", "Redis L2 Distributed Cache");
        m.put("circuitState", state.name());
        m.put("simulateOutageActive", simulateRedisOutage.get());
        m.put("consecutiveFailures", consecutiveFailures.get());
        m.put("totalExponentialBackoffRetries", totalRetries.get());
        m.put("gracefulDegradedFallbacks", degradedFallbacks.get());
        return m;
    }
}

