package com.surgedynamic.surgedynamic_backend.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "sd_pricing_zone_rules")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PricingZoneRule {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false)
    private String zoneCode;

    private String zoneName;
    private String tenantOrg;

    // Feature 1: Non-Linear Curve (LINEAR, EXPONENTIAL, SIGMOID)
    private String pricingCurve;

    // Feature 2: Storm Safety Policy (HAZARD_SURGE or SAFETY_SUSPEND)
    private String stormSafetyPolicy;

    // Feature 4: Tiered Distance Slabs (0-5 km, 5-15 km, >15 km)
    private double baseFare;
    private double slab1RatePerKm; // 0 to 5 km
    private double slab2RatePerKm; // 5 to 15 km
    private double slab3RatePerKm; // Above 15 km

    // Feature 5: Duration, Waiting & Minimum Trip Fare
    private double perMinuteRate;
    private int freeWaitingMins;
    private double waitingRatePerMin;
    private double minTripFare;

    private double minMultiplier;
    private double maxSurgeCap;
    private double weatherWeight;
    private double trafficWeight;
    private boolean active;
    private LocalDateTime updatedAt;
}
