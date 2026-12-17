package com.surgedynamic.surgedynamic_backend.observability;

import com.surgedynamic.surgedynamic_backend.distributed.BackpressureAndClusterService;
import com.surgedynamic.surgedynamic_backend.distributed.DependencyCircuitBreaker;
import com.surgedynamic.surgedynamic_backend.distributed.MultiLevelCacheService;
import com.surgedynamic.surgedynamic_backend.model.RequestTraceRecord;
import com.surgedynamic.surgedynamic_backend.repository.RequestTraceRecordRepository;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ObservabilityTelemetryService {

    private final RequestTraceRecordRepository traceRepo;
    private final MultiLevelCacheService cacheService;
    private final DependencyCircuitBreaker circuitBreaker;
    private final BackpressureAndClusterService clusterService;

    private final Deque<Map<String, Object>> structuredJsonLogs = new ConcurrentLinkedDeque<>();
    private final Map<String, AtomicLong> errorCategoryCounts = new ConcurrentHashMap<>();
    private final Deque<Long> recentRequestTimestampsMs = new ConcurrentLinkedDeque<>();
    private final AtomicLong manualCacheEvictions = new AtomicLong(2);

    @PostConstruct
    public void seedBaselineTracesAndLogs() {
        if (traceRepo.count() == 0) {
            Object[][] seeds = {
                {"REQ-1001", "QuickRide Mobility", "INDORE_CENTRAL", "BIKE_TAXI", 85, 45, 1.18, 142.5, "INR", "L1_CAFFEINE", 0.4, 0.3, 0.2, 0.15, 1.1, 0.35, 2.5},
                {"REQ-1002", "QuickRide Mobility", "INDORE_AIRPORT", "PREMIUM_CAB", 140, 35, 1.56, 389.0, "INR", "L1_CAFFEINE", 0.5, 0.3, 0.3, 0.18, 1.3, 0.42, 3.0},
                {"REQ-1003", "ZomatoFlash", "MUMBAI_BKC", "EXPRESS_DELIVERY", 175, 30, 2.15, 265.0, "INR", "L2_REDIS", 0.6, 0.4, 1.2, 0.20, 1.4, 0.50, 4.3},
                {"REQ-1004", "QuickRide Mobility", "SPECIAL_EVENT_ZONE", "PREMIUM_CAB", 210, 28, 2.45, 34.80, "USD", "L1_CAFFEINE", 0.5, 0.3, 0.2, 0.16, 1.2, 0.44, 2.8},
                {"REQ-1005", "QuickRide Mobility", "INDORE_CENTRAL", "AUTO_RICKSHAW", 110, 40, 1.32, 168.0, "INR", "L1_CAFFEINE", 0.4, 0.2, 0.2, 0.14, 1.0, 0.36, 2.3},
                {"REQ-1006", "ZomatoFlash", "BLR_KORAMANGALA", "EXPRESS_DELIVERY", 195, 32, 2.28, 290.0, "INR", "L1_CAFFEINE", 0.5, 0.3, 0.2, 0.19, 1.3, 0.41, 2.9},
                {"REQ-1007", "QuickRide Mobility", "AIRPORT_ZONE", "PREMIUM_CAB", 160, 30, 1.88, 412.0, "INR", "DB_ORIGIN", 0.6, 0.4, 2.8, 0.22, 1.5, 0.48, 6.0},
                {"REQ-1008", "QuickRide Mobility", "INDORE_CENTRAL", "BIKE_TAXI", 130, 34, 1.48, 195.0, "INR", "L1_CAFFEINE", 0.4, 0.3, 0.2, 0.15, 1.1, 0.35, 2.5}
            };
            for (int i = 0; i < seeds.length; i++) {
                Object[] s = seeds[i];
                RequestTraceRecord rec = RequestTraceRecord.builder()
                    .traceId((String) s[0]).tenantOrg((String) s[1]).zoneCode((String) s[2]).businessType((String) s[3])
                    .activeDemand((int) s[4]).availableSupply((int) s[5])
                    .surgeMultiplier((double) s[6]).finalPrice((double) s[7]).currency((String) s[8])
                    .cacheLayer((String) s[9])
                    .authMs((double) s[10]).rateLimitMs((double) s[11]).ruleFetchMs((double) s[12])
                    .pricingCalcMs((double) s[13]).quoteStorageMs((double) s[14]).otherMs((double) s[15])
                    .totalServerMs((double) s[16]).status("SUCCESS")
                    .recordedAt(Instant.now().minus((seeds.length - i) * 4L, ChronoUnit.MINUTES))
                    .build();
                traceRepo.save(rec);
                appendStructuredLog("INFO", rec.getTraceId(), rec.getTenantOrg(), rec.getZoneCode(),
                    "Pricing quote evaluated (" + rec.getSurgeMultiplier() + "x)", rec.getTotalServerMs());
            }
        }
    }

    public void recordQuoteTrace(RequestTraceRecord trace) {
        traceRepo.save(trace);
        long nowMs = System.currentTimeMillis();
        recentRequestTimestampsMs.addLast(nowMs);
        while (!recentRequestTimestampsMs.isEmpty() && nowMs - recentRequestTimestampsMs.peekFirst() > 60_000L) {
            recentRequestTimestampsMs.pollFirst();
        }
        appendStructuredLog(
            "SUCCESS".equals(trace.getStatus()) ? "INFO" : "WARN",
            trace.getTraceId(), trace.getTenantOrg(), trace.getZoneCode(),
            "Quote " + trace.getStatus() + " • surge=" + trace.getSurgeMultiplier() + "x • price=" + trace.getFinalPrice(),
            trace.getTotalServerMs()
        );
    }

    public void recordErrorCategory(String category, String tenantOrg, String zoneCode, String message) {
        errorCategoryCounts.computeIfAbsent(category, k -> new AtomicLong(0)).incrementAndGet();
        appendStructuredLog("ERROR", "ERR-" + (System.currentTimeMillis() % 10000), tenantOrg, zoneCode, category + ": " + message, 0.5);
    }

    public void incrementCacheEviction() {
        manualCacheEvictions.incrementAndGet();
    }

    private void appendStructuredLog(String level, String traceId, String tenant, String zone, String msg, double latencyMs) {
        Map<String, Object> log = new LinkedHashMap<>();
        log.put("timestamp", Instant.now().toString());
        log.put("level", level);
        log.put("service", "surgedynamic-pricing-engine");
        log.put("traceId", traceId);
        log.put("tenant", tenant);
        log.put("zone", zone);
        log.put("latencyMs", Math.round(latencyMs * 100.0) / 100.0);
        log.put("message", msg);
        structuredJsonLogs.addFirst(log);
        while (structuredJsonLogs.size() > 40) structuredJsonLogs.pollLast();
    }

    // F88 - F99: Complete Production Observability Snapshot
    public Map<String, Object> getFullObservabilitySnapshot() {
        List<RequestTraceRecord> traces = traceRepo.findTop30ByOrderByRecordedAtDesc();
        List<Double> latencies = traces.stream().map(RequestTraceRecord::getTotalServerMs).sorted().toList();

        double p50 = percentile(latencies, 0.50);
        double p95 = percentile(latencies, 0.95);
        double p99 = percentile(latencies, 0.99);

        long nowMs = System.currentTimeMillis();
        while (!recentRequestTimestampsMs.isEmpty() && nowMs - recentRequestTimestampsMs.peekFirst() > 60_000L) {
            recentRequestTimestampsMs.pollFirst();
        }
        double liveRps = Math.round((Math.max(1, recentRequestTimestampsMs.size()) / 60.0) * 100.0) / 100.0;

        long totalSuccess = Math.max(1L, traceRepo.countByStatus("SUCCESS"));
        long totalErrors = errorCategoryCounts.values().stream().mapToLong(AtomicLong::get).sum();
        long totalRequests = totalSuccess + totalErrors;
        double errorRatePct = Math.round(((double) totalErrors / totalRequests) * 10000.0) / 100.0;

        // F99: Real SLI / SLO / SLA & Error Budget Computation
        double actualAvailabilitySli = Math.round((100.0 - errorRatePct) * 100.0) / 100.0;
        long under50msCount = latencies.stream().filter(l -> l < 50.0).count();
        double latencySli = latencies.isEmpty() ? 100.0 : Math.round(((double) under50msCount / latencies.size()) * 10000.0) / 100.0;
        double sloTarget = 99.90;
        double slaCommitment = 99.50;
        double errorBudgetRemainingPct = Math.max(0.0, Math.min(100.0, Math.round(((actualAvailabilitySli - slaCommitment) / (100.0 - slaCommitment)) * 1000.0) / 10.0));

        // F89 & F90: Historical Pricing Analytics + Surge Trend Series (chronological order)
        List<RequestTraceRecord> chrono = new ArrayList<>(traces);
        Collections.reverse(chrono);
        List<Map<String, Object>> surgeTrend = chrono.stream().map(t -> Map.<String, Object>of(
            "traceId", t.getTraceId(),
            "zoneCode", t.getZoneCode(),
            "surgeMultiplier", t.getSurgeMultiplier(),
            "finalPrice", t.getFinalPrice(),
            "latencyMs", t.getTotalServerMs()
        )).toList();

        Map<String, Double> zoneAvgSurge = traces.stream().collect(
            Collectors.groupingBy(RequestTraceRecord::getZoneCode,
                Collectors.averagingDouble(RequestTraceRecord::getSurgeMultiplier))
        );

        // F98: Tenant Usage Analytics
        Map<String, Long> tenantRequestCounts = traces.stream().collect(
            Collectors.groupingBy(t -> t.getTenantOrg() == null ? "QuickRide Mobility" : t.getTenantOrg(), Collectors.counting())
        );

        // F94: Cache Performance Monitoring
        Map<String, Object> cacheStats = new LinkedHashMap<>(cacheService.getCacheStats());
        cacheStats.put("manualAndPolicyEvictions", manualCacheEvictions.get());

        // F97: Active Threshold Alerting System
        List<Map<String, Object>> alerts = new ArrayList<>();
        if (p99 > 50.0) alerts.add(Map.of("severity", "CRITICAL", "rule", "P99_LATENCY_BREACH", "message", "P99 latency (" + p99 + "ms) exceeded 50ms SLO"));
        if (circuitBreaker.isDegraded()) alerts.add(Map.of("severity", "WARNING", "rule", "REDIS_CIRCUIT_OPEN", "message", "L2 Redis degraded — serving via L1 Caffeine fallback"));
        if (errorRatePct > 1.0) alerts.add(Map.of("severity", "CRITICAL", "rule", "ERROR_BUDGET_BURN", "message", "Error rate (" + errorRatePct + "%) above 1.0% threshold"));
        if (alerts.isEmpty()) alerts.add(Map.of("severity", "HEALTHY", "rule", "ALL_SLOS_NOMINAL", "message", "Latency, error budget, and dependencies within SLO targets"));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("latencyPercentiles", Map.of("p50Ms", p50, "p95Ms", p95, "p99Ms", p99, "sampleSize", latencies.size()));
        out.put("throughputAndErrors", Map.of(
            "requestsPerSecond", liveRps,
            "totalRequestsObserved", totalRequests,
            "errorRatePercent", errorRatePct,
            "errorCategories", errorCategoryCounts,
            "shedded503Count", clusterService.getClusterAndBackpressureMetrics().get("totalSheddedRequests503")
        ));
        out.put("cachePerformance", cacheStats);
        out.put("sliSloSla", Map.of(
            "sliAvailabilityPercent", actualAvailabilitySli,
            "sliLatencyUnder50msPercent", latencySli,
            "sloInternalTargetPercent", sloTarget,
            "slaCustomerCommitmentPercent", slaCommitment,
            "errorBudgetRemainingPercent", errorBudgetRemainingPct,
            "slaStatus", actualAvailabilitySli >= slaCommitment ? "COMPLIANT" : "AT_RISK"
        ));
        out.put("zoneAvgSurgeAnalytics", zoneAvgSurge);
        out.put("surgeTrendSeries", surgeTrend);
        out.put("tenantUsageBreakdown", tenantRequestCounts);
        out.put("activeAlerts", alerts);
        out.put("auditLedgerTraces", traces);
        out.put("structuredJsonLogs", new ArrayList<>(structuredJsonLogs));
        return out;
    }

    private double percentile(List<Double> sorted, double p) {
        if (sorted.isEmpty()) return 0.0;
        int idx = Math.min(sorted.size() - 1, (int) Math.floor(p * sorted.size()));
        return Math.round(sorted.get(idx) * 100.0) / 100.0;
    }
}
