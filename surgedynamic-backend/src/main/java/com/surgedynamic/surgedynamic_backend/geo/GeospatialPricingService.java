package com.surgedynamic.surgedynamic_backend.geo;

import com.surgedynamic.surgedynamic_backend.model.GeoZoneBoundary;
import com.surgedynamic.surgedynamic_backend.model.PricingZoneRule;
import com.surgedynamic.surgedynamic_backend.repository.GeoZoneBoundaryRepository;
import com.surgedynamic.surgedynamic_backend.repository.PricingZoneRuleRepository;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
@RequiredArgsConstructor
public class GeospatialPricingService {

    private final GeoZoneBoundaryRepository geoRepo;
    private final PricingZoneRuleRepository ruleRepo;
    private final ObjectMapper mapper = new ObjectMapper();

    // F45 & F46: Live Zone-Wise Demand & Supply State (O(1) memory reads)
    private final Map<String, Integer> liveZoneDemand = new ConcurrentHashMap<>();
    private final Map<String, Integer> liveZoneSupply = new ConcurrentHashMap<>();
    private final List<SseEmitter> sseEmitters = new CopyOnWriteArrayList<>();
    // Configurable 5-tier Demand/Supply Ratio thresholds (Improvement 2)
    private double tNormal = 1.0, tModerate = 1.5, tHigh = 2.0, tExtreme = 3.0;
    private final Map<String, Long> lastUpdatedEpoch = new ConcurrentHashMap<>();
    private final Map<SseEmitter, String> emitterTenants = new ConcurrentHashMap<>();

    public Map<String, Double> getThresholds() {
        return Map.of("normal", tNormal, "moderate", tModerate, "high", tHigh, "extreme", tExtreme);
    }

    public Map<String, Double> updateThresholds(Map<String, Double> req) {
        if (req.containsKey("normal")) tNormal = req.get("normal");
        if (req.containsKey("moderate")) tModerate = req.get("moderate");
        if (req.containsKey("high")) tHigh = req.get("high");
        if (req.containsKey("extreme")) tExtreme = req.get("extreme");
        return getThresholds();
    }

    private String classifyHeat(double ratio) {
        if (ratio > tExtreme) return "EXTREME";
        if (ratio >= tHigh) return "HIGH";
        if (ratio >= tModerate) return "MODERATE";
        if (ratio >= tNormal) return "NORMAL";
        return "LOW";
    }

    private double quickSurge(int demand, int supply) {
        if (supply <= 0) return 3.0;
        double ratio = (double) demand / supply;
        if (ratio <= 1.0) return 1.0;
        double raw = 1.0 + Math.max(0.0, (2.1 / (1.0 + Math.exp(-1.15 * (ratio - 2.35)))) - 0.35);
        return Math.round(Math.min(raw, 3.2) * 100.0) / 100.0;
    }


    @PostConstruct
    public void seedMultiCityGeofences() {
        if (geoRepo.count() == 0) {
            List<GeoZoneBoundary> boundaries = List.of(
                // 1) Indore Outer Metro (Low Priority = 20) — overlaps with Indore Airport & Rajwada!
                GeoZoneBoundary.builder()
                    .zoneCode("INDORE_METRO").cityCode("INDORE").cityName("Indore")
                    .timezone("Asia/Kolkata").zoneName("Indore City Metro Belt")
                    .centerLat(22.7196).centerLng(75.8577).priority(20)
                    .polygonJson("[[22.65,75.78],[22.65,75.94],[22.79,75.94],[22.79,75.78]]").build(),
                // 2) Indore Rajwada / Central (High Priority = 80, inside INDORE_METRO)
                GeoZoneBoundary.builder()
                    .zoneCode("INDORE_CENTRAL").cityCode("INDORE").cityName("Indore")
                    .timezone("Asia/Kolkata").zoneName("Indore Rajwada & Vijay Nagar Core")
                    .centerLat(22.7196).centerLng(75.8577).priority(80)
                    .polygonJson("[[22.70,75.83],[22.70,75.89],[22.75,75.89],[22.75,75.83]]").build(),
                // 3) Indore Airport (Highest Priority = 100)
                GeoZoneBoundary.builder()
                    .zoneCode("INDORE_AIRPORT").cityCode("INDORE").cityName("Indore")
                    .timezone("Asia/Kolkata").zoneName("Devi Ahilya Bai Holkar Airport")
                    .centerLat(22.7218).centerLng(75.8011).priority(100)
                    .polygonJson("[[22.71,75.79],[22.71,75.82],[22.74,75.82],[22.74,75.79]]").build(),
                // 4) Mumbai BKC & Airport (F50 Multi-City)
                GeoZoneBoundary.builder()
                    .zoneCode("MUMBAI_BKC").cityCode("MUMBAI").cityName("Mumbai")
                    .timezone("Asia/Kolkata").zoneName("Mumbai BKC Financial Hub")
                    .centerLat(19.0650).centerLng(72.8680).priority(90)
                    .polygonJson("[[19.04,72.84],[19.04,72.90],[19.10,72.90],[19.10,72.84]]").build(),
                // 5) Bengaluru Koramangala Tech Hub
                GeoZoneBoundary.builder()
                    .zoneCode("BLR_KORAMANGALA").cityCode("BENGALURU").cityName("Bengaluru")
                    .timezone("Asia/Kolkata").zoneName("Bengaluru Koramangala Startup Belt")
                    .centerLat(12.9352).centerLng(77.6245).priority(85)
                    .polygonJson("[[12.91,77.60],[12.91,77.65],[12.96,77.65],[12.96,77.60]]").build(),
                // 6) New York Manhattan (Different Timezone: America/New_York)
                GeoZoneBoundary.builder()
                    .zoneCode("MANHATTAN_GENERAL").cityCode("NEW_YORK").cityName("New York")
                    .timezone("America/New_York").zoneName("Manhattan General")
                    .defaultCurrency("USD")
                    .centerLat(40.7549).centerLng(-73.9840).priority(50)
                    .polygonJson("[[40.70,-74.02],[40.70,-73.96],[40.80,-73.96],[40.80,-74.02]]").build(),
                GeoZoneBoundary.builder()
                    .zoneCode("MANHATTAN_BUSINESS").cityCode("NEW_YORK").cityName("New York")
                    .timezone("America/New_York").zoneName("Manhattan Business District")
                    .defaultCurrency("USD")
                    .centerLat(40.7549).centerLng(-73.9840).priority(95)
                    .polygonJson("[[40.73,-74.00],[40.73,-73.97],[40.78,-73.97],[40.78,-74.00]]").build(),
                GeoZoneBoundary.builder()
                    .zoneCode("SPECIAL_EVENT_ZONE").cityCode("NEW_YORK").cityName("New York")
                    .timezone("America/New_York").zoneName("Special Event Zone (Times Square)")
                    .defaultCurrency("USD")
                    .centerLat(40.7549).centerLng(-73.9840).priority(100)
                    .polygonJson("[[40.745,-73.992],[40.745,-73.978],[40.765,-73.978],[40.765,-73.992]]").build()

            );
            geoRepo.saveAll(boundaries);
        }

        // Ensure corresponding PricingZoneRules exist & seed live demand/supply
        geoRepo.findAll().forEach(g -> {
            liveZoneDemand.putIfAbsent(g.getZoneCode(), g.getPriority() >= 85 ? 145 : 65);
            liveZoneSupply.putIfAbsent(g.getZoneCode(), g.getPriority() >= 85 ? 32 : 55);
                        boolean isUsd = "USD".equalsIgnoreCase(g.getDefaultCurrency());
            if (ruleRepo.findByZoneCodeIgnoreCase(g.getZoneCode()).isEmpty()) {
                ruleRepo.save(PricingZoneRule.builder()
                    .zoneCode(g.getZoneCode()).zoneName(g.getZoneName()).tenantOrg("QuickRide Mobility")
                    .pricingCurve("SIGMOID").stormSafetyPolicy("HAZARD_SURGE")
                    .baseFare(isUsd ? 4.50 : (g.getPriority() >= 90 ? 90.0 : 50.0))
                    .slab1RatePerKm(isUsd ? 1.85 : 14.0)
                    .slab2RatePerKm(isUsd ? 1.45 : 11.0)
                    .slab3RatePerKm(isUsd ? 1.20 : 9.0)
                    .perMinuteRate(isUsd ? 0.45 : 2.2)
                    .freeWaitingMins(3)
                    .waitingRatePerMin(isUsd ? 0.50 : 3.0)
                    .minTripFare(isUsd ? 6.00 : 65.0)
                    .minMultiplier(1.0)
                    .maxSurgeCap("MANHATTAN_GENERAL".equals(g.getZoneCode()) ? 2.0
                        : "SPECIAL_EVENT_ZONE".equals(g.getZoneCode()) ? 2.5
                        : g.getPriority() >= 90 ? 3.0 : 2.5)
                    .weatherWeight(0.25).trafficWeight(0.25).active(true).updatedAt(LocalDateTime.now()).build());
            }
        });


    }

    // F43: Ray-Casting Point-in-Polygon Algorithm
       public void validateCoordinates(double lat, double lng) {
        if (Double.isNaN(lat) || Double.isNaN(lng) || lat < -90.0 || lat > 90.0 || lng < -180.0 || lng > 180.0) {
            throw new IllegalArgumentException("Invalid coordinates: latitude must be [-90,90] and longitude [-180,180]");
        }
    }

    private boolean isPointOnSegment(double px, double py, double ax, double ay, double bx, double by) {
        double cross = (px - ax) * (by - ay) - (py - ay) * (bx - ax);
        if (Math.abs(cross) > 1e-9) return false;
        return px >= Math.min(ax, bx) - 1e-9 && px <= Math.max(ax, bx) + 1e-9
            && py >= Math.min(ay, by) - 1e-9 && py <= Math.max(ay, by) + 1e-9;
    }

    // ST_Covers semantics: includes both interior points AND exact polygon boundary points
    public boolean isPointInPolygon(double lat, double lng, String polygonJson) {
        try {
            List<List<Double>> poly = mapper.readValue(polygonJson, new TypeReference<>() {});
            int n = poly.size();
            if (n < 3) return false;

            // Fast Bounding-Box (MBR) Spatial Pre-Filter before ray-casting
            double minLat = Double.MAX_VALUE, maxLat = -Double.MAX_VALUE;
            double minLng = Double.MAX_VALUE, maxLng = -Double.MAX_VALUE;
            for (List<Double> p : poly) {
                if (p.get(0) < minLat) minLat = p.get(0);
                if (p.get(0) > maxLat) maxLat = p.get(0);
                if (p.get(1) < minLng) minLng = p.get(1);
                if (p.get(1) > maxLng) maxLng = p.get(1);
            }
            if (lat < minLat - 1e-9 || lat > maxLat + 1e-9 || lng < minLng - 1e-9 || lng > maxLng + 1e-9) {
                return false;
            }

            boolean inside = false;
            for (int i = 0, j = n - 1; i < n; j = i++) {
                double xi = poly.get(i).get(0), yi = poly.get(i).get(1);
                double xj = poly.get(j).get(0), yj = poly.get(j).get(1);
                if (isPointOnSegment(lat, lng, xj, yj, xi, yi)) return true; // Exact boundary hit
                boolean intersect = ((yi > lng) != (yj > lng))
                    && (lat < (xj - xi) * (lng - yi) / ((yj - yi) == 0 ? 1e-12 : (yj - yi)) + xi);
                if (intersect) inside = !inside;
            }
            return inside;
        } catch (Exception e) {
            return false;
        }
    }


        public double polygonArea(String polygonJson) {
        try {
            List<List<Double>> poly = mapper.readValue(polygonJson, new TypeReference<>() {});
            double area = 0.0;
            int n = poly.size();
            for (int i = 0, j = n - 1; i < n; j = i++) {
                area += (poly.get(j).get(0) * poly.get(i).get(1)) - (poly.get(i).get(0) * poly.get(j).get(1));
            }
            return Math.abs(area) / 2.0;
        } catch (Exception e) {
            return Double.MAX_VALUE;
        }
    }

        public void validatePolygon(String polygonJson) {
        List<List<Double>> poly;
        try {
            poly = mapper.readValue(polygonJson, new TypeReference<>() {});
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid polygon JSON format");
        }
        if (poly == null || poly.size() < 3) {
            throw new IllegalArgumentException("Polygon must have at least 3 vertices");
        }
        for (List<Double> p : poly) {
            if (p.size() < 2 || p.get(0) < -90 || p.get(0) > 90 || p.get(1) < -180 || p.get(1) > 180) {
                throw new IllegalArgumentException("Latitude must be [-90,90] and Longitude [-180,180]");
            }
        }
        if (polygonArea(polygonJson) < 1e-9) {
            throw new IllegalArgumentException("Zero-area or collinear polygon rejected");
        }
        int n = poly.size();
        for (int i = 0; i < n; i++) {
            double[] a1 = {poly.get(i).get(0), poly.get(i).get(1)};
            double[] a2 = {poly.get((i + 1) % n).get(0), poly.get((i + 1) % n).get(1)};
            for (int j = i + 2; j < n; j++) {
                if (i == 0 && j == n - 1) continue;
                double[] b1 = {poly.get(j).get(0), poly.get(j).get(1)};
                double[] b2 = {poly.get((j + 1) % n).get(0), poly.get((j + 1) % n).get(1)};
                if (segmentsIntersect(a1, a2, b1, b2)) {
                    throw new IllegalArgumentException("Self-intersecting polygon rejected");
                }
            }
        }
    }

    private boolean segmentsIntersect(double[] p1, double[] p2, double[] q1, double[] q2) {
        double d1 = cross(q1, q2, p1), d2 = cross(q1, q2, p2);
        double d3 = cross(p1, p2, q1), d4 = cross(p1, p2, q2);
        return ((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0));
    }

    private double cross(double[] a, double[] b, double[] c) {
        return (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
    }

    public GeoZoneBoundary updateGeofence(String zoneCode, GeoZoneBoundary req) {
        GeoZoneBoundary existing = geoRepo.findByZoneCodeIgnoreCase(zoneCode)
            .orElseThrow(() -> new IllegalArgumentException("Zone not found: " + zoneCode));
        if (req.getPolygonJson() != null && !req.getPolygonJson().isBlank()) {
            validatePolygon(req.getPolygonJson());
            existing.setPolygonJson(req.getPolygonJson());
            existing.setCenterLat(req.getCenterLat());
            existing.setCenterLng(req.getCenterLng());
        }
        if (req.getZoneName() != null && !req.getZoneName().isBlank()) existing.setZoneName(req.getZoneName());
        if (req.getPriority() > 0) existing.setPriority(req.getPriority());
        return geoRepo.save(existing);
    }

    public void deleteGeofence(String zoneCode) {
        GeoZoneBoundary existing = geoRepo.findByZoneCodeIgnoreCase(zoneCode)
            .orElseThrow(() -> new IllegalArgumentException("Zone not found: " + zoneCode));
        geoRepo.delete(existing);
        liveZoneDemand.remove(existing.getZoneCode());
        liveZoneSupply.remove(existing.getZoneCode());
    }


    // F44 + F49 + F50: Auto-Detect Zone & Resolve Overlaps
       public Map<String, Object> resolveLocation(double lat, double lng) {
        validateCoordinates(lat, lng);
        List<GeoZoneBoundary> matches = geoRepo.findAll().stream()
            .filter(g -> isPointInPolygon(lat, lng, g.getPolygonJson()))
            .sorted(Comparator.comparingInt(GeoZoneBoundary::getPriority).reversed()
                .thenComparingDouble(g -> polygonArea(g.getPolygonJson()))
                .thenComparing(GeoZoneBoundary::getZoneCode))
            .toList();

        GeoZoneBoundary winner;
        String matchMethod;
        String reason = "SINGLE_POLYGON_MATCH";
        if (!matches.isEmpty()) {
            winner = matches.get(0);
            if (matches.size() > 1) {
                matchMethod = "POLYGON_OVERLAP_PRIORITY_RESOLVED";
                GeoZoneBoundary second = matches.get(1);
                if (winner.getPriority() > second.getPriority()) reason = "HIGHEST_PRIORITY";
                else if (polygonArea(winner.getPolygonJson()) < polygonArea(second.getPolygonJson())) reason = "SMALLER_POLYGON_AREA_TIE_BREAKER";
                else reason = "STABLE_ZONE_ID_TIE_BREAKER";
            } else {
                matchMethod = "POLYGON_EXACT_MATCH";
            }
        } else {
            winner = geoRepo.findAll().stream()
                .min(Comparator.comparingDouble(g -> Math.hypot(g.getCenterLat() - lat, g.getCenterLng() - lng)))
                .orElseThrow(() -> new IllegalStateException("No geofence zones configured"));
            matchMethod = "NEAREST_ZONE_FALLBACK";
            reason = "OUTSIDE_POLYGONS_FALLBACK";
        }

        String zc = winner.getZoneCode();
        int demand = liveZoneDemand.getOrDefault(zc, 80);
        int supply = liveZoneSupply.getOrDefault(zc, 35);

        List<String> rankedList = matches.stream()
            .map(m -> m.getZoneCode() + " P" + m.getPriority())
            .toList();

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("latitude", lat);
        out.put("longitude", lng);
        out.put("matchedZoneCode", zc);
        out.put("matchedZoneName", winner.getZoneName());
        out.put("cityCode", winner.getCityCode());
        out.put("cityName", winner.getCityName());
        out.put("timezone", winner.getTimezone());
        out.put("defaultCurrency", winner.getDefaultCurrency() != null ? winner.getDefaultCurrency() : "INR");
        out.put("priority", winner.getPriority());
        out.put("resolutionMethod", matchMethod);
        out.put("resolutionReason", reason);
        out.put("overlappingZonesCount", matches.size());
        out.put("overlappedZoneCodes", rankedList);
        out.put("liveDemand", demand);
        out.put("liveSupply", supply);
        out.put("heatLevel", classifyHeat(supply == 0 ? demand : (double) demand / supply));
        return out;
    }

    // F45 + F46 + F48: Live Market Demand/Supply Pulse + SSE Broadcast
       public Map<String, Object> updateMarketPulse(String zoneCode, int demandDelta, int supplyDelta, Integer exactDemand, Integer exactSupply) {
        String zc = zoneCode.toUpperCase();
                if ((demandDelta < 0 && exactDemand == null && liveZoneDemand.getOrDefault(zc, 0) + demandDelta < 0)
                || (supplyDelta < 0 && exactSupply == null && liveZoneSupply.getOrDefault(zc, 0) + supplyDelta < 0)) {
            throw new IllegalArgumentException("Negative demand or supply not allowed");
        }
        if ((exactDemand != null && exactDemand < 0) || (exactSupply != null && exactSupply < 0)) {
            throw new IllegalArgumentException("Negative demand or supply rejected");
        }

        int newD = exactDemand != null ? Math.max(0, exactDemand) : Math.max(0, liveZoneDemand.getOrDefault(zc, 80) + demandDelta);
        int newS = exactSupply != null ? Math.max(0, exactSupply) : Math.max(0, liveZoneSupply.getOrDefault(zc, 35) + supplyDelta);
        liveZoneDemand.put(zc, newD);
        liveZoneSupply.put(zc, newS);
        long nowSec = java.time.Instant.now().getEpochSecond();
        lastUpdatedEpoch.put(zc, nowSec);

        GeoZoneBoundary g = geoRepo.findByZoneCodeIgnoreCase(zc).orElse(null);
        double ratio = newS == 0 ? newD : Math.round(((double) newD / newS) * 100.0) / 100.0;

        Map<String, Object> evt = new LinkedHashMap<>();
        evt.put("event", "MARKET_UPDATE");
        evt.put("city", g != null ? g.getCityCode() : "UNKNOWN");
        evt.put("zone", zc);
        evt.put("demand", newD);
        evt.put("supply", newS);
        evt.put("ratio", ratio);
        evt.put("surge", quickSurge(newD, newS));
        evt.put("heatLevel", classifyHeat(ratio));
        evt.put("updatedAtEpoch", nowSec);
        broadcastSse("MARKET_UPDATE", evt);
        return evt;
    }

    public SseEmitter subscribeLiveStream(String tenantOrg) {
        SseEmitter emitter = new SseEmitter(0L);
        emitterTenants.put(emitter, tenantOrg);
        Runnable cleanup = () -> emitterTenants.remove(emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(e -> cleanup.run());
        try {
            emitter.send(SseEmitter.event().name("CONNECTED").data(Map.of(
                "status", "CONNECTED", "tenant", tenantOrg,
                "ts", java.time.Instant.now().getEpochSecond()
            )));
        } catch (Exception e) {
            cleanup.run();
        }
        return emitter;
    }

    @org.springframework.scheduling.annotation.Scheduled(fixedRate = 15000)
    public void sendSseHeartbeat() {
        if (emitterTenants.isEmpty()) return;
        broadcastSse("HEARTBEAT", Map.of("ts", java.time.Instant.now().getEpochSecond()));
    }

    private void broadcastSse(String eventName, Object payload) {
        for (SseEmitter emitter : new ArrayList<>(emitterTenants.keySet())) {
            try {
                emitter.send(SseEmitter.event().name(eventName).data(payload));
            } catch (Exception e) {
                emitterTenants.remove(emitter);
            }
        }
    }


    // F41 + F42 + F43: Create Custom Polygon Geofence
        public GeoZoneBoundary saveCustomGeofence(GeoZoneBoundary zone) {
        zone.setZoneCode(zone.getZoneCode().toUpperCase().replace(" ", "_"));
        zone.setCityCode(zone.getCityCode().toUpperCase().replace(" ", "_"));
        if (zone.getTimezone() == null || zone.getTimezone().isBlank()) zone.setTimezone("Asia/Kolkata");
        GeoZoneBoundary saved = geoRepo.save(zone);
        liveZoneDemand.putIfAbsent(saved.getZoneCode(), 90);
        liveZoneSupply.putIfAbsent(saved.getZoneCode(), 30);
        if (ruleRepo.findByZoneCodeIgnoreCase(saved.getZoneCode()).isEmpty()) {
            ruleRepo.save(PricingZoneRule.builder()

                .zoneCode(saved.getZoneCode()).zoneName(saved.getZoneName()).tenantOrg("QuickRide Mobility")
                .pricingCurve("SIGMOID").stormSafetyPolicy("HAZARD_SURGE").baseFare(55.0)
                .slab1RatePerKm(13.0).slab2RatePerKm(10.5).slab3RatePerKm(9.0).perMinuteRate(2.0)
                .freeWaitingMins(3).waitingRatePerMin(2.5).minTripFare(60.0).minMultiplier(1.0).maxSurgeCap(2.8)
                .weatherWeight(0.25).trafficWeight(0.25).active(true).updatedAt(LocalDateTime.now()).build());
        }
        return saved;
    }

       public List<Map<String, Object>> getAllZonesWithLiveHeat() {
        long nowSec = java.time.Instant.now().getEpochSecond();
        return geoRepo.findAll().stream().map(g -> {
            int d = liveZoneDemand.getOrDefault(g.getZoneCode(), 70);
            int s = liveZoneSupply.getOrDefault(g.getZoneCode(), 40);
            double ratio = s == 0 ? d : Math.round(((double) d / s) * 100.0) / 100.0;
            long upd = lastUpdatedEpoch.computeIfAbsent(g.getZoneCode(), k -> nowSec);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("zoneCode", g.getZoneCode());
            m.put("cityCode", g.getCityCode());
            m.put("cityName", g.getCityName());
            m.put("timezone", g.getTimezone());
            m.put("zoneName", g.getZoneName());
            m.put("centerLat", g.getCenterLat());
            m.put("centerLng", g.getCenterLng());
            m.put("priority", g.getPriority());
            m.put("polygonJson", g.getPolygonJson());
            m.put("liveDemand", d);
            m.put("liveSupply", s);
            m.put("ratio", ratio);
            m.put("currentSurge", quickSurge(d, s));
            m.put("heatLevel", classifyHeat(ratio));
            m.put("updatedAtEpoch", upd);
            return m;
        }).toList();
    }
}




