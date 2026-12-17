package com.surgedynamic.surgedynamic_backend.model;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "sd_price_lock_quotes")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PriceLockQuote {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false, length = 40)
    private String quoteId;

    @Column(nullable = false)
    private String tenantOrg;

    private String zoneCode;
    private String businessType;
    private BigDecimal lockedPrice;
    private String currency;
    private String policyVersion;
    private double appliedMultiplier;
    private String customerRef;
    private String bindingHash;
    private String signature;


    @Column(nullable = false)
    private String status; // ACTIVE, REDEEMED, EXPIRED, CANCELLED

    private Instant createdAt;
    private Instant expiresAt;
    private Instant redeemedAt;
}
