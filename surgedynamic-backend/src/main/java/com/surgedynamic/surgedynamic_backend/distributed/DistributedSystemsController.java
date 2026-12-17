package com.surgedynamic.surgedynamic_backend.distributed;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/distributed")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class DistributedSystemsController {

    private final MultiLevelCacheService cacheService;
    private final DependencyCircuitBreaker circuitBreaker;
    private final TransactionalOutboxService outboxService;
    private final BackpressureAndClusterService clusterService;
    private final DistributedBenchmarkService benchmarkService;

    @GetMapping("/telemetry")
    public Map<String, Object> getDistributedTelemetry() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("multiLevelCache", cacheService.getCacheStats());
        m.put("circuitBreaker", circuitBreaker.getTelemetry());
        m.put("transactionalOutbox", outboxService.getOutboxMetrics());
        m.put("clusterAndBackpressure", clusterService.getClusterAndBackpressureMetrics());
        return m;
    }

    @PostMapping("/cache/stampede")
    public Map<String, Object> testStampede(@RequestBody(required = false) Map<String, Object> req) {
        String zone = req != null ? String.valueOf(req.getOrDefault("zoneCode", "AIRPORT_ZONE")) : "AIRPORT_ZONE";
        int threads = req != null && req.get("threads") != null ? Integer.parseInt(String.valueOf(req.get("threads"))) : 200;
        return cacheService.runStampedeProof(zone, threads);
    }

    @PostMapping("/cache/invalidate")
    public Map<String, Object> invalidateCache(@RequestBody(required = false) Map<String, Object> req) {
        String zone = req != null ? String.valueOf(req.getOrDefault("zoneCode", "AIRPORT_ZONE")) : "AIRPORT_ZONE";
        cacheService.invalidateRule(zone);
        return Map.of("invalidated", true, "zoneCode", zone.toUpperCase());
    }

    @PostMapping("/chaos/redis")
    public Map<String, Object> toggleRedisOutage(@RequestBody Map<String, Object> req) {
        boolean outage = Boolean.parseBoolean(String.valueOf(req.getOrDefault("simulateOutage", false)));
        circuitBreaker.setSimulateOutage(outage);
        return circuitBreaker.getTelemetry();
    }

    @PostMapping("/backpressure/limit")
    public Map<String, Object> updateBackpressureLimit(@RequestBody Map<String, Object> req) {
        int limit = Integer.parseInt(String.valueOf(req.getOrDefault("maxInFlightLimit", 60)));
        clusterService.setMaxInFlightLimit(limit);
        return clusterService.getClusterAndBackpressureMetrics();
    }

    @PostMapping("/benchmark/load")
    public Map<String, Object> runLoadBenchmark(@RequestBody(required = false) Map<String, Object> req) {
        int total = req != null && req.get("totalRequests") != null ? Integer.parseInt(String.valueOf(req.get("totalRequests"))) : 500;
        int conc = req != null && req.get("concurrency") != null ? Integer.parseInt(String.valueOf(req.get("concurrency"))) : 50;
        String zone = req != null ? String.valueOf(req.getOrDefault("zoneCode", "AIRPORT_ZONE")) : "AIRPORT_ZONE";
        return benchmarkService.runConcurrentLoadTest(total, conc, zone);
    }

    @PostMapping("/benchmark/race")
    public Map<String, Object> runRaceBenchmark(@RequestBody(required = false) Map<String, Object> req) {
        int threads = req != null && req.get("threads") != null ? Integer.parseInt(String.valueOf(req.get("threads"))) : 50;
        return benchmarkService.runDoubleRedemptionRaceProof(threads);
    }
}
