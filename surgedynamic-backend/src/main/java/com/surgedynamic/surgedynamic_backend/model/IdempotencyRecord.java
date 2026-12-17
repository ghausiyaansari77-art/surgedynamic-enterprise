package com.surgedynamic.surgedynamic_backend.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "sd_idempotency_records",
       uniqueConstraints = @UniqueConstraint(columnNames = {"tenantOrg", "idempotencyKey"}))
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class IdempotencyRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String tenantOrg;

    @Column(nullable = false, length = 128)
    private String idempotencyKey;

    @Column(nullable = false, length = 64)
    private String requestHash;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String responseJson;

    private Instant createdAt;
    private Instant expiresAt;
}
