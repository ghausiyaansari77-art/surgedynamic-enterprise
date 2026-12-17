package com.surgedynamic.surgedynamic_backend.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "sd_quote_events")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class QuoteLifecycleEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 40)
    private String quoteId;

    @Column(nullable = false)
    private String tenantOrg;

    @Column(nullable = false)
    private String eventType; // QUOTE_CREATED, QUOTE_REDEEMED, QUOTE_EXPIRED, QUOTE_CANCELLED

    private String detail;
    private Instant occurredAt;
}
