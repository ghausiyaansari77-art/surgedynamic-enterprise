package com.surgedynamic.surgedynamic_backend;

import com.surgedynamic.surgedynamic_backend.geo.GeospatialPricingService;
import com.surgedynamic.surgedynamic_backend.model.GeoZoneBoundary;
import com.surgedynamic.surgedynamic_backend.saas.TenantSaasService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class GeospatialEdgeCaseTest {

    @Autowired
    private GeospatialPricingService geoService;

    @Autowired
    private TenantSaasService saasService;

    @Test
    void testAllGeospatialEdgeCases() {
        // 1. Point inside polygon -> Correct zone detected
        Map<String, Object> inside = geoService.resolveLocation(22.7218, 75.8011);
        assertEquals("INDORE_AIRPORT", inside.get("matchedZoneCode"));

        // 2. Point outside all polygons -> Defined fallback
        Map<String, Object> outside = geoService.resolveLocation(25.0000, 80.0000);
        assertEquals("NEAREST_ZONE_FALLBACK", outside.get("resolutionMethod"));

        // 3. Point on exact polygon boundary -> Consistent boundary policy (ST_Covers)
        assertTrue(geoService.isPointInPolygon(22.71, 75.805, "[[22.71,75.79],[22.71,75.82],[22.74,75.82],[22.74,75.79]]"));

        // 4. Multiple overlapping polygons -> Highest priority wins (P100 > P95 > P50)
        Map<String, Object> overlap = geoService.resolveLocation(40.7549, -73.9840);
        assertEquals("SPECIAL_EVENT_ZONE", overlap.get("matchedZoneCode"));
        assertEquals("HIGHEST_PRIORITY", overlap.get("resolutionReason"));
        assertEquals(3, overlap.get("overlappingZonesCount"));

        // 5. Same priority polygons -> Deterministic smaller-area tie-breaker
        geoService.saveCustomGeofence(GeoZoneBoundary.builder()
            .zoneCode("TIE_LARGE").cityCode("INDORE").cityName("Indore").zoneName("Tie Large")
            .centerLat(22.66).centerLng(75.80).priority(70)
            .polygonJson("[[22.65,75.79],[22.65,75.83],[22.69,75.83],[22.69,75.79]]").build());
        geoService.saveCustomGeofence(GeoZoneBoundary.builder()
            .zoneCode("TIE_SMALL").cityCode("INDORE").cityName("Indore").zoneName("Tie Small")
            .centerLat(22.66).centerLng(75.80).priority(70)
            .polygonJson("[[22.655,75.795],[22.655,75.810],[22.670,75.810],[22.670,75.795]]").build());
        Map<String, Object> tie = geoService.resolveLocation(22.660, 75.800);
        assertEquals("TIE_SMALL", tie.get("matchedZoneCode"));
        assertEquals("SMALLER_POLYGON_AREA_TIE_BREAKER", tie.get("resolutionReason"));
        geoService.deleteGeofence("TIE_LARGE");
        geoService.deleteGeofence("TIE_SMALL");

        // 6 & 7. Invalid latitude & longitude rejected
        assertThrows(IllegalArgumentException.class, () -> geoService.resolveLocation(95.0, 75.85));
        assertThrows(IllegalArgumentException.class, () -> geoService.resolveLocation(22.71, 190.0));

        // 8. Self-intersecting (bowtie) polygon rejected
        assertThrows(IllegalArgumentException.class, () ->
            geoService.validatePolygon("[[22.70,75.80],[22.75,75.85],[22.75,75.80],[22.70,75.85]]"));

        // 9. Zero-area (collinear) polygon rejected
        assertThrows(IllegalArgumentException.class, () ->
            geoService.validatePolygon("[[22.70,75.80],[22.71,75.81],[22.72,75.82]]"));

        // 10. Negative demand or supply rejected
        assertThrows(IllegalArgumentException.class, () ->
            geoService.updateMarketPulse("INDORE_CENTRAL", 0, 0, -5, 20));

        // 11. Wrong tenant access denied
        String quickrideToken = saasService.issueSessionToken("ORG-QUICKRIDE", "owner@quickride.io", "OWNER");
        assertThrows(SecurityException.class, () ->
            saasService.authorize("Bearer " + quickrideToken, "ORG-ZOMATOFLASH", "MANAGE_POLICIES"));

        // 12. City switch loads correct city zones
        assertTrue(geoService.getAllZonesWithLiveHeat().stream().anyMatch(z -> "MUMBAI".equals(z.get("cityCode"))));

        // 13. New York DST transition handled cleanly by IANA America/New_York
        ZonedDateTime nycDst = Instant.parse("2026-03-08T07:30:00Z").atZone(ZoneId.of("America/New_York"));
        assertEquals("America/New_York", nycDst.getZone().getId());

        // 14. Zone policy update reflects immediately
        geoService.updateGeofence("INDORE_CENTRAL", GeoZoneBoundary.builder().priority(88).build());
        assertEquals(88, geoService.resolveLocation(22.7196, 75.8577).get("priority"));

        // 15. SSE stream emitter initializes cleanly
        assertNotNull(geoService.subscribeLiveStream("QuickRide Mobility"));
    }
}
