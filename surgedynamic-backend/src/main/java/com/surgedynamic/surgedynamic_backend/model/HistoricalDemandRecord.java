package com.surgedynamic.surgedynamic_backend.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "sd_historical_demand_records")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class HistoricalDemandRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String zoneCode;

    private String dayType;          // WEEKDAY, WEEKEND, HOLIDAY
    private String seasonTag;        // MONSOON, FESTIVE_PEAK, REGULAR
    private int hourOfDay;           // 0..23
    private int predictedDemand;
    private int actualDemand;
    private int predictedSupply;
    private int actualSupply;
    private double realizedSurge;
    private String dataSource;       // SYNTHETIC_HISTORICAL_BASELINE or LIVE_OBSERVED
    private Instant recordedAt;
}
