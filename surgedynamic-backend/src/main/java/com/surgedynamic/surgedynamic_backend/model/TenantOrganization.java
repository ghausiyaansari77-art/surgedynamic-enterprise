package com.surgedynamic.surgedynamic_backend.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "sd_tenant_organizations")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TenantOrganization {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false, length = 32)
    private String orgId;

    @Column(unique = true, nullable = false)
    private String companyName;

    private String businessVertical; // BIKE_TAXI, FOOD_DELIVERY, COURIER, LOGISTICS
    private String planTier;         // FREE, PRO, ENTERPRISE
    private double maxSurgeCap;
    private int quoteTtlSec;
    private int rateLimitPerSec;
    private long dailyQuota;
    private long monthlyQuota;
    private boolean active;
    private Instant createdAt;
}
