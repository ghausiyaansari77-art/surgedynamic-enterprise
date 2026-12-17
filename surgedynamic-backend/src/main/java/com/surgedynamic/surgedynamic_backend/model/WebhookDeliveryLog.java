package com.surgedynamic.surgedynamic_backend.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "sd_webhook_deliveries")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WebhookDeliveryLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false, length = 24)
    private String deliveryId;      // e.g., WHK-4821

    private String tenantOrg;
    private String targetUrl;
    private String eventType;       // quote.created, quote.redeemed
    private String payloadJson;
    private String hmacSignature;
    private int httpStatus;
    private int attemptCount;
    private String status;          // DELIVERED, FAILED_RETRYABLE
    private Instant lastAttemptAt;
}
