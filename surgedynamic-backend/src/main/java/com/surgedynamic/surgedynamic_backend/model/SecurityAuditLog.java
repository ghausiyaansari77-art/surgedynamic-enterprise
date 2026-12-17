package com.surgedynamic.surgedynamic_backend.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "sd_security_audit_logs")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SecurityAuditLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 24)
    private String requestId;     // e.g., REQ-1029

    private String tenantOrg;
    private String clientIp;
    private String endpoint;
    private String eventType;     // REPLAY_BLOCKED, IP_BLOCKED, ABUSE_DETECTED, RATE_LIMIT_EXCEEDED, AUTH_OK
    private String algorithm;     // TOKEN_BUCKET, SLIDING_WINDOW, FIXED_WINDOW, LEAKY_BUCKET
    private String outcome;       // ALLOWED, BLOCKED
    private String details;
    private Instant createdAt;
}
