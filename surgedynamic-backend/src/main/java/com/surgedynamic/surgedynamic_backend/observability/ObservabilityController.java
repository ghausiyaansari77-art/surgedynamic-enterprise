package com.surgedynamic.surgedynamic_backend.observability;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/observability")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class ObservabilityController {

    private final ObservabilityTelemetryService telemetryService;

    @GetMapping("/overview")
    public Map<String, Object> getObservabilityOverview() {
        return telemetryService.getFullObservabilitySnapshot();
    }

    @PostMapping("/simulate-error")
    public Map<String, Object> recordTestError(@RequestBody(required = false) Map<String, String> req) {
        String category = req != null ? req.getOrDefault("category", "400_VALIDATION_ERROR") : "400_VALIDATION_ERROR";
        String tenant = req != null ? req.getOrDefault("tenantOrg", "QuickRide Mobility") : "QuickRide Mobility";
        String zone = req != null ? req.getOrDefault("zoneCode", "INDORE_CENTRAL") : "INDORE_CENTRAL";
        telemetryService.recordErrorCategory(category, tenant, zone, "Simulated error budget burn check");
        return Map.of("recorded", true, "category", category);
    }
}
