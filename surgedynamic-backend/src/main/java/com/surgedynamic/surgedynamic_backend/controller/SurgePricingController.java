package com.surgedynamic.surgedynamic_backend.controller;

import com.surgedynamic.surgedynamic_backend.model.ApiTenantKey;
import com.surgedynamic.surgedynamic_backend.model.EventSurgePolicy;
import com.surgedynamic.surgedynamic_backend.model.PricingZoneRule;
import com.surgedynamic.surgedynamic_backend.quote.IdempotencyService;
import com.surgedynamic.surgedynamic_backend.service.SurgePricingEngineService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/surge")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class SurgePricingController {

    private final SurgePricingEngineService surgeService;
    private final IdempotencyService idempotencyService;
    private final com.surgedynamic.surgedynamic_backend.saas.ApiKeyGovernanceService keyGovService;
    private final com.surgedynamic.surgedynamic_backend.saas.TenantRateAndQuotaService rateQuotaService;
    private final com.surgedynamic.surgedynamic_backend.geo.GeospatialPricingService geoService;
    private final com.surgedynamic.surgedynamic_backend.distributed.BackpressureAndClusterService clusterService;


         @PostMapping("/quote")
    public ResponseEntity<Map<String, Object>> calculateSurgeQuote(
            @RequestBody Map<String, Object> request,
            @RequestHeader(value = "x-api-key", required = false) String apiKey,
            @RequestHeader(value = "x-tenant-org", defaultValue = "QuickRide Mobility") String tenantOrg,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
                        if (!clusterService.tryEnter()) {
            return ResponseEntity.status(503).header("Retry-After", "1")
                .body(Map.of("serviceAvailable", false, "code", "LOAD_SHEDDING_503", "error", "Server busy — backpressure active"));
        }
        try {

        String effectiveTenant = tenantOrg;
        Map<String, Object> mutableReq = new java.util.LinkedHashMap<>(request);

        if (apiKey != null && !apiKey.isBlank()) {
            var org = keyGovService.authenticateApiKey(apiKey);
            rateQuotaService.checkAndConsume(org);
            effectiveTenant = org.getCompanyName(); // F33: Anti-spoofing authoritative tenant
            mutableReq.put("tenantOrgOverride", org.getCompanyName());
            mutableReq.put("tenantMaxCapOverride", org.getMaxSurgeCap());
            mutableReq.putIfAbsent("lockDurationSec", org.getQuoteTtlSec());
            mutableReq.putIfAbsent("businessType", org.getBusinessVertical());
        }

            if (mutableReq.containsKey("latitude") && mutableReq.containsKey("longitude")) {
            double lat = Double.parseDouble(String.valueOf(mutableReq.get("latitude")));
            double lng = Double.parseDouble(String.valueOf(mutableReq.get("longitude")));
            Map<String, Object> geo = geoService.resolveLocation(lat, lng);
            mutableReq.put("zoneCode", geo.get("matchedZoneCode"));
            mutableReq.putIfAbsent("timezone", geo.get("timezone"));
            if (mutableReq.get("currency") == null || String.valueOf(mutableReq.get("currency")).isBlank()) {
            mutableReq.put("currency", geo.get("defaultCurrency"));
            }
            mutableReq.putIfAbsent("activeDemand", geo.get("liveDemand"));
            mutableReq.putIfAbsent("availableSupply", geo.get("liveSupply"));
            mutableReq.put("geoResolution", geo);
        }


        final String finalTenant = effectiveTenant;
        Map<String, Object> res = idempotencyService.executeIdempotent(
            finalTenant, idempotencyKey, mutableReq,
            () -> surgeService.calculateQuote(mutableReq, apiKey)
        );
        if (Boolean.TRUE.equals(res.get("conflict"))) {
            return ResponseEntity.status(409).body(res);
        }
        return ResponseEntity.ok(res);

                } finally {
            clusterService.exit();
        }

    }


    @PostMapping("/weather/sync")
    public Map<String, Object> syncCachedWeather(@RequestBody Map<String, String> payload) {
        return surgeService.syncWeatherCache(
            payload.getOrDefault("zoneCode", "AIRPORT_ZONE"),
            payload.getOrDefault("weatherCondition", "CLEAR")
        );
    }

    @GetMapping("/events")
    public List<EventSurgePolicy> getAllEvents() {
        return surgeService.getAllEvents();
    }

    @PostMapping("/events")
    public EventSurgePolicy createEventPolicy(@RequestBody Map<String, Object> payload) {
        return surgeService.createEventPolicy(payload);
    }

    @PostMapping("/emergency-cap")
    public Map<String, Object> setEmergencyCap(@RequestBody Map<String, Object> payload) {
        double cap = Double.parseDouble(String.valueOf(payload.getOrDefault("emergencyMaxCap", 4.0)));
        boolean enabled = Boolean.parseBoolean(String.valueOf(payload.getOrDefault("enabled", false)));
        return surgeService.configureEmergencyCap(enabled, cap);
    }

    @GetMapping("/lock/{quoteId}")
    public Map<String, Object> verifyPriceLock(@PathVariable String quoteId) {
        return surgeService.verifyPriceLock(quoteId);
    }

    @PostMapping("/benchmark")
    public Map<String, Object> runStressBenchmark(@RequestBody Map<String, Object> request) {
        int iterations = Integer.parseInt(String.valueOf(request.getOrDefault("iterations", 500)));
        String zoneCode = String.valueOf(request.getOrDefault("zoneCode", "AIRPORT_ZONE"));
        return surgeService.runLatencyBenchmark(iterations, zoneCode);
    }

    @GetMapping("/zones")
    public List<PricingZoneRule> getAllZones() {
        return surgeService.getAllZones();
    }

    @PostMapping("/zones")
    public PricingZoneRule createOrUpdateZone(@RequestBody PricingZoneRule rule) {
        return surgeService.saveZoneRule(rule);
    }

    @GetMapping("/keys")
    public List<ApiTenantKey> getAllApiKeys() {
        return surgeService.getAllApiKeys();
    }

    @PostMapping("/keys")
    public ApiTenantKey generateTenantKey(@RequestBody Map<String, String> payload) {
        return surgeService.generateApiKey(
            payload.getOrDefault("companyName", "Acme Mobility"),
            payload.getOrDefault("planTier", "GROWTH")
        );
    }

    @GetMapping("/telemetry")
    public Map<String, Object> getTelemetryDashboard() {
        return surgeService.getTelemetryOverview();
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleInvalidMarketInput(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(Map.of(
            "serviceAvailable", false,
            "availabilityStatus", "INVALID_INPUT",
            "error", ex.getMessage()
        ));
    }

        @ExceptionHandler(SecurityException.class)
    public ResponseEntity<Map<String, Object>> handleAuthError(SecurityException ex) {
        return ResponseEntity.status(401).body(Map.of("serviceAvailable", false, "error", ex.getMessage()));
    }

    @ExceptionHandler(com.surgedynamic.surgedynamic_backend.saas.RateLimitExceededException.class)
    public ResponseEntity<Map<String, Object>> handleRateLimit(com.surgedynamic.surgedynamic_backend.saas.RateLimitExceededException ex) {
        return ResponseEntity.status(429)
            .header("Retry-After", "1")
            .body(Map.of("serviceAvailable", false, "code", ex.getCode(), "error", ex.getMessage()));
    }

}
