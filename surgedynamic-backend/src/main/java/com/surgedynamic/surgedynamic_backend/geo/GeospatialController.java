package com.surgedynamic.surgedynamic_backend.geo;

import com.surgedynamic.surgedynamic_backend.model.GeoZoneBoundary;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/geo")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class GeospatialController {

    private final GeospatialPricingService geoService;

    @GetMapping("/zones")
    public List<Map<String, Object>> listGeoZones() {
        return geoService.getAllZonesWithLiveHeat();
    }

    @PostMapping("/zones")
    public GeoZoneBoundary createGeoZone(@RequestBody GeoZoneBoundary zone) {
        return geoService.saveCustomGeofence(zone);
    }

        @PutMapping("/zones/{zoneCode}")
    public GeoZoneBoundary updateGeoZone(@PathVariable String zoneCode, @RequestBody GeoZoneBoundary zone) {
        return geoService.updateGeofence(zoneCode, zone);
    }

    @DeleteMapping("/zones/{zoneCode}")
    public Map<String, Object> deleteGeoZone(@PathVariable String zoneCode) {
        geoService.deleteGeofence(zoneCode);
        return Map.of("deleted", true, "zoneCode", zoneCode.toUpperCase());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public org.springframework.http.ResponseEntity<Map<String, Object>> handleInvalidGeo(IllegalArgumentException ex) {
        return org.springframework.http.ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
    }


    @PostMapping("/resolve")
    public Map<String, Object> resolveCoordinates(@RequestBody Map<String, Object> coords) {
        double lat = Double.parseDouble(String.valueOf(coords.get("latitude")));
        double lng = Double.parseDouble(String.valueOf(coords.get("longitude")));
        return geoService.resolveLocation(lat, lng);
    }

    @PostMapping("/pulse")
    public Map<String, Object> updatePulse(@RequestBody Map<String, Object> req) {
        String zoneCode = String.valueOf(req.getOrDefault("zoneCode", "INDORE_CENTRAL"));
        int dDelta = Integer.parseInt(String.valueOf(req.getOrDefault("demandDelta", 0)));
        int sDelta = Integer.parseInt(String.valueOf(req.getOrDefault("supplyDelta", 0)));
        Integer exactD = req.containsKey("exactDemand") ? Integer.parseInt(String.valueOf(req.get("exactDemand"))) : null;
        Integer exactS = req.containsKey("exactSupply") ? Integer.parseInt(String.valueOf(req.get("exactSupply"))) : null;
        return geoService.updateMarketPulse(zoneCode, dDelta, sDelta, exactD, exactS);
    }

        @GetMapping("/thresholds")
    public Map<String, Double> getThresholds() {
        return geoService.getThresholds();
    }

    @PostMapping("/thresholds")
    public Map<String, Double> setThresholds(@RequestBody Map<String, Double> req) {
        return geoService.updateThresholds(req);
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamMarketUpdates(
            @RequestParam(defaultValue = "QuickRide Mobility") String tenant,
            @RequestParam(defaultValue = "sd_live_enterprise_demo_2026") String apiKey) {
        if (apiKey.isBlank()) throw new SecurityException("API key required for SSE stream");
        return geoService.subscribeLiveStream(tenant);
    }
}


