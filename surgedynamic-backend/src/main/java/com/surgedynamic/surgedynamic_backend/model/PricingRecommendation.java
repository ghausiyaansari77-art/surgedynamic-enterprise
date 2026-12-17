package com.surgedynamic.surgedynamic_backend.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "sd_pricing_recommendations")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PricingRecommendation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false, length = 32)
    private String recommendationId;

    @Column(nullable = false)
    private String tenantOrg;

    @Column(nullable = false)
    private String zoneCode;

    private String title;
    private String rationale;
    private double currentMaxCap;
    private double recommendedMaxCap;
    private double currentBaseFare;
    private double recommendedBaseFare;
    private String status;           // PENDING_APPROVAL, APPROVED, REJECTED
    private String reviewedBy;
    private Instant createdAt;
    private Instant reviewedAt;
}
