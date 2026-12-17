package com.surgedynamic.surgedynamic_backend.distributed;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.surgedynamic.surgedynamic_backend.model.PricingZoneRule;
import com.surgedynamic.surgedynamic_backend.repository.PricingZoneRuleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

@Service
@RequiredArgsConstructor
public class MultiLevelCacheService {

    private final PricingZoneRuleRepository ruleRepo;
    private final DependencyCircuitBreaker circuitBreaker;
    private final ObjectMapper mapper = new ObjectMapper();

    @Autowired(required = false)
    private StringRedisTemplate redis;

    // F62: L1 Local Caffeine Cache (30s TTL, max 500 hot rules)
    private final Cache<String, PricingZoneRule> l1Cache = Caffeine.newBuilder()
        .maximumSize(500)
        .expireAfterWrite(Duration.ofSeconds(30))
        .build();

    // F64: Singleflight Coalescing Map (prevents DB stampede on cache miss)
    private final ConcurrentHashMap<String, CompletableFuture<PricingZoneRule>> inFlight = new ConcurrentHashMap<>();

    private final AtomicLong l1Hits = new AtomicLong(0);
    private final AtomicLong l2Hits = new AtomicLong(0);
    private final AtomicLong dbLoads = new AtomicLong(0);
    private final AtomicLong stampedeCoalesced = new AtomicLong(0);

    public PricingZoneRule getRuleMultiLevel(String zoneCode) {
        String key = zoneCode.toUpperCase();

        // 1) L1 Caffeine Hit (~0.01ms)
        PricingZoneRule local = l1Cache.getIfPresent(key);
        if (local != null) {
            l1Hits.incrementAndGet();
            return local;
        }

        // 2) L2 Redis Hit protected by Circuit Breaker + Graceful Degradation
        PricingZoneRule remote = circuitBreaker.executeWithResilience(
            () -> {
                if (redis == null) return null;
                String json = redis.opsForValue().get("sd:l2:rule:" + key);
                if (json == null) return null;
                try { return mapper.readValue(json, PricingZoneRule.class); } catch (Exception e) { return null; }
            },
            () -> null
        );
        if (remote != null) {
            l2Hits.incrementAndGet();
            l1Cache.put(key, remote);
            return remote;
        }

        // 3) F64 Singleflight Stampede Prevention: N concurrent misses -> 1 DB load
        CompletableFuture<PricingZoneRule> newFuture = new CompletableFuture<>();
        CompletableFuture<PricingZoneRule> existing = inFlight.putIfAbsent(key, newFuture);
        if (existing != null) {
            stampedeCoalesced.incrementAndGet();
            return existing.join();
        }

        try {
            dbLoads.incrementAndGet();
            PricingZoneRule loaded = ruleRepo.findByZoneCodeIgnoreCase(key)
                .orElseGet(() -> ruleRepo.findByZoneCodeIgnoreCase("AIRPORT_ZONE").orElseThrow());
            l1Cache.put(key, loaded);
            circuitBreaker.executeWithResilience(() -> {
                if (redis != null) {
                    try {
                        redis.opsForValue().set("sd:l2:rule:" + key, mapper.writeValueAsString(loaded), Duration.ofSeconds(120));
                    } catch (Exception ignored) { }
                }
                return true;
            }, () -> false);
            newFuture.complete(loaded);
            return loaded;
        } catch (Exception ex) {
            newFuture.completeExceptionally(ex);
            throw ex;
        } finally {
            inFlight.remove(key);
        }
    }

    // F63: Cache Invalidation across L1 Caffeine + L2 Redis
    public void invalidateRule(String zoneCode) {
        String key = zoneCode.toUpperCase();
        l1Cache.invalidate(key);
        circuitBreaker.executeWithResilience(() -> {
            if (redis != null) redis.delete("sd:l2:rule:" + key);
            return true;
        }, () -> false);
    }

    // Proof helper: 200 concurrent cache-miss threads -> only 1 DB query!
    public Map<String, Object> runStampedeProof(String zoneCode, int concurrentThreads) {
        invalidateRule(zoneCode);
        long beforeDb = dbLoads.get();
        long beforeCoalesced = stampedeCoalesced.get();
        int threads = Math.max(10, Math.min(concurrentThreads, 500));

        ExecutorService pool = Executors.newFixedThreadPool(Math.min(threads, 64));
        CountDownLatch startGate = new CountDownLatch(1);
        AtomicInteger success = new AtomicInteger(0);
        List<Future<?>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                try {
                    startGate.await();
                    if (getRuleMultiLevel(zoneCode) != null) success.incrementAndGet();
                } catch (Exception ignored) { }
            }));
        }
        startGate.countDown();
        for (Future<?> f : futures) { try { f.get(); } catch (Exception ignored) { } }
        pool.shutdown();

        return Map.of(
            "zoneCode", zoneCode.toUpperCase(),
            "concurrentCacheMissRequests", threads,
            "successfulResponses", success.get(),
            "actualDbQueriesExecuted", dbLoads.get() - beforeDb,
            "stampedeRequestsCoalesced", stampedeCoalesced.get() - beforeCoalesced
        );
    }

    public Map<String, Object> getCacheStats() {
        long total = l1Hits.get() + l2Hits.get() + dbLoads.get() + stampedeCoalesced.get();
        double hitRatio = total == 0 ? 100.0 : Math.round(((double) (l1Hits.get() + l2Hits.get() + stampedeCoalesced.get()) / total) * 1000.0) / 10.0;
        return Map.of(
            "l1CaffeineHits", l1Hits.get(),
            "l2RedisHits", l2Hits.get(),
            "dbOriginLoads", dbLoads.get(),
            "stampedeCoalescedWaiters", stampedeCoalesced.get(),
            "effectiveCacheHitRatioPercent", hitRatio
        );
    }
}
