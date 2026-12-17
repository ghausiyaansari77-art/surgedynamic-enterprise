package com.surgedynamic.surgedynamic_backend.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "sd_surge_audit_logs")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SurgeAuditLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String quoteId;       // Price Lock Token e.g., QTE-84920
    private String zoneCode;
    private String tenantOrg;
    private int activeDemand;
    private int availableSupply;
    private String weatherCondition;
    private String trafficLevel;
    private double surgeMultiplier;
    private double basePrice;
    private double finalPrice;
    private double executionTimeMs; // Measured microsecond latency in ms!
    private LocalDateTime createdAt;
}

