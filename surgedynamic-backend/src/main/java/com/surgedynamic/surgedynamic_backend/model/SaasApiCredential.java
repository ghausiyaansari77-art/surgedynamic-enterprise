package com.surgedynamic.surgedynamic_backend.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "sd_saas_api_credentials")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SaasApiCredential {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false, length = 32)
    private String keyId;

    @Column(nullable = false)
    private String orgId;

    @Column(nullable = false)
    private String companyName;

    private String label;
    private String keyPrefix; // e.g. sd_live_9f8a12... (masked preview)

    @Column(unique = true, nullable = false, length = 64)
    private String keyHash;   // SHA-256 hash only — plaintext never stored

    @Column(nullable = false)
    private String status;    // ACTIVE, ROTATING, REVOKED

    private Instant graceExpiresAt; // F31: Zero-downtime rotation window
    private long totalCalls;
    private Instant createdAt;
    private Instant revokedAt;
}

