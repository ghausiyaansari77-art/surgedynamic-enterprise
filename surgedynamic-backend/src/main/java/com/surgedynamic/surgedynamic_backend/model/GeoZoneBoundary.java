package com.surgedynamic.surgedynamic_backend.model;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "sd_geo_zone_boundaries")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GeoZoneBoundary {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false)
    private String zoneCode;      // e.g., INDORE_AIRPORT, INDORE_CENTRAL

    @Column(nullable = false)
    private String cityCode;      // e.g., INDORE, MUMBAI, BENGALURU, NEW_YORK

    private String cityName;
    private String timezone;     // e.g., Asia/Kolkata, America/New_York
    private String defaultCurrency; // INR, USD, EUR, JPY
    private String zoneName;
    private double centerLat;
    private double centerLng;
    private int priority;         // Higher wins on overlap (e.g., Airport=100 > Metro=20)

    @Column(columnDefinition = "TEXT", nullable = false)
    private String polygonJson;   // JSON array of [lat, lng] vertices
}
