package com.surgedynamic.surgedynamic_backend.distributed;

import com.surgedynamic.surgedynamic_backend.model.PriceLockQuote;
import com.surgedynamic.surgedynamic_backend.quote.QuoteLockService;
import com.surgedynamic.surgedynamic_backend.service.SurgePricingEngineService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

@Service
@RequiredArgsConstructor
public class DistributedBenchmarkService {

    private final SurgePricingEngineService pricingService;
    private final BackpressureAndClusterService clusterService;
    private final QuoteLockService quoteLockService;

    // F67 & F75: Concurrent Load Test (Pure Engine + End-to-End P50/P95/P99 + Backpressure)
    public Map<String, Object> runConcurrentLoadTest(int totalRequests, int concurrency, String zoneCode) {
        int total = Math.max(20, Math.min(totalRequests, 5000));
        int threads = Math.max(1, Math.min(concurrency, 200));
        String zc = (zoneCode == null || zoneCode.isBlank()) ? "AIRPORT_ZONE" : zoneCode.toUpperCase();

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch gate = new CountDownLatch(1);
        List<Double> apiLatencies = Collections.synchronizedList(new ArrayList<>(total));
        List<Double> pureEngineLatencies = Collections.synchronizedList(new ArrayList<>(total));
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger shedded503Count = new AtomicInteger(0);
        AtomicInteger errorCount = new AtomicInteger(0);

        Map<String, Object> baseReq = Map.of(
            "zoneCode", zc,
            "activeDemand", 140,
            "availableSupply", 30,
            "distanceKm", 8.5,
            "durationMin", 20,
            "benchmarkMode", true
        );

        List<Future<?>> tasks = new ArrayList<>(total);
        for (int i = 0; i < total; i++) {
            tasks.add(pool.submit(() -> {
                try {
                    gate.await();
                    long reqStart = System.nanoTime();
                    if (!clusterService.tryEnter()) {
                        shedded503Count.incrementAndGet();
                        return;
                    }
                    try {
                        clusterService.routeToBalancedNode();
                        Map<String, Object> out = pricingService.calculateQuote(baseReq, null);
                        double pureMs = Double.parseDouble(String.valueOf(out.getOrDefault("executionTimeMs", 0.15)));
                        pureEngineLatencies.add(pureMs);
                        successCount.incrementAndGet();
                    } finally {
                        clusterService.exit();
                    }
                    double totalMs = (System.nanoTime() - reqStart) / 1_000_000.0;
                    apiLatencies.add(totalMs);
                } catch (Exception e) {
                    errorCount.incrementAndGet();
                }
            }));
        }

        long wallStart = System.nanoTime();
        gate.countDown();
        for (Future<?> f : tasks) {
            try { f.get(); } catch (Exception ignored) { }
        }
        double wallSec = Math.max(0.001, (System.nanoTime() - wallStart) / 1_000_000_000.0);
        pool.shutdown();

        Collections.sort(apiLatencies);
        Collections.sort(pureEngineLatencies);

        double p50 = percentile(apiLatencies, 0.50);
        double p95 = percentile(apiLatencies, 0.95);
        double p99 = percentile(apiLatencies, 0.99);
        double pureP50 = percentile(pureEngineLatencies, 0.50);
        double errRatePct = Math.round(((double) errorCount.get() / total) * 10000.0) / 100.0;

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("totalRequests", total);
        res.put("concurrencyLevel", threads);
        res.put("zoneCode", zc);
        res.put("successfulResponses", successCount.get());
        res.put("loadShedded503Count", shedded503Count.get());
        res.put("unexpectedErrorCount", errorCount.get());
        res.put("errorRatePercent", errRatePct);
        res.put("purePricingP50Ms", pureP50);
        res.put("apiP50LatencyMs", p50);
        res.put("apiP95LatencyMs", p95);
        res.put("apiP99LatencyMs", p99);
        res.put("throughputRequestsPerSec", Math.round((total / wallSec) * 10.0) / 10.0);
        res.put("p99TargetUnder50msMet", p99 < 50.0);
        return res;
    }

    // F67 & F75: Simultaneous Double-Redemption Race Proof (Target: Duplicate Redemptions = 0)
    public Map<String, Object> runDoubleRedemptionRaceProof(int competingThreads) {
        int threads = Math.max(5, Math.min(competingThreads, 100));
               PriceLockQuote locked = quoteLockService.issueLock(
            "QuickRide Mobility", "AIRPORT_ZONE", "BIKE_TAXI",
            java.math.BigDecimal.valueOf(250.0), "INR", "v1.0", 300, 1.5, "RACE-CUST-01", "RACE-FP-01"
        );


        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch gate = new CountDownLatch(1);
        AtomicInteger redeemedSuccess = new AtomicInteger(0);
        AtomicInteger blockedConflicts = new AtomicInteger(0);

        List<Future<?>> tasks = new ArrayList<>(threads);
        for (int i = 0; i < threads; i++) {
            tasks.add(pool.submit(() -> {
                try {
                    gate.await();
                   Map<String, Object> r = quoteLockService.redeem(locked.getQuoteId(), "QuickRide Mobility", "RACE-CUST-01", "RACE-FP-01");

                    if (Boolean.TRUE.equals(r.get("redeemed"))) redeemedSuccess.incrementAndGet();
                    else blockedConflicts.incrementAndGet();
                } catch (Exception e) {
                    blockedConflicts.incrementAndGet();
                }
            }));
        }
        gate.countDown();
        for (Future<?> f : tasks) {
            try { f.get(); } catch (Exception ignored) { }
        }
        pool.shutdown();

        int duplicates = Math.max(0, redeemedSuccess.get() - 1);
        return Map.of(
            "quoteId", locked.getQuoteId(),
            "competingConcurrentThreads", threads,
            "successfulRedemptions", redeemedSuccess.get(),
            "blockedDuplicateAttempts", blockedConflicts.get(),
            "duplicateQuoteRedemptions", duplicates,
            "zeroDuplicateGuaranteePassed", duplicates == 0 && redeemedSuccess.get() == 1
        );
    }

    private double percentile(List<Double> sorted, double p) {
        if (sorted.isEmpty()) return 0.0;
        int idx = Math.min(sorted.size() - 1, (int) Math.floor(p * sorted.size()));
        return Math.round(sorted.get(idx) * 1000.0) / 1000.0;
    }
}
