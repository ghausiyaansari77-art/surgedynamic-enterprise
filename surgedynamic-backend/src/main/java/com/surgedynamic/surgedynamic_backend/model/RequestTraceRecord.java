package com.surgedynamic.surgedynamic_backend.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "sd_request_traces")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RequestTraceRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 24)
    private String traceId;          // e.g., REQ-4821

    private String tenantOrg;
    private String zoneCode;
    private String businessType;
    private int activeDemand;
    private int availableSupply;
    private double surgeMultiplier;
    private double finalPrice;
    private String currency;
    private String cacheLayer;       // L1_CAFFEINE, L2_REDIS, DB_ORIGIN

    // F95: Distributed Tracing Span Breakdown (ms)
    private double authMs;
    private double rateLimitMs;
    private double ruleFetchMs;
    private double pricingCalcMs;
    private double quoteStorageMs;
    private double otherMs;
    private double totalServerMs;

    private String status;           // SUCCESS, RATE_LIMITED, VALIDATION_ERR, SHEDDED_503
    private Instant recordedAt;
}
