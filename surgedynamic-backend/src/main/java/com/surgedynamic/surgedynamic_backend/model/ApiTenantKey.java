package com.surgedynamic.surgedynamic_backend.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "sd_api_tenant_keys")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ApiTenantKey {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false)
    private String apiKey;

    private String companyName;
    private String planTier;
    private int rateLimitPerMin;
    private double tenantMaxCap; // Feature 9: Tenant-level maximum surge cap
    private long totalRequestsServed;
    private boolean active;
    private LocalDateTime createdAt;
}
