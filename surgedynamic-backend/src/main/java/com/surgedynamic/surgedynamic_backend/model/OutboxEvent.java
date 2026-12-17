package com.surgedynamic.surgedynamic_backend.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "sd_outbox_events")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OutboxEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false, length = 32)
    private String eventId;

    private String eventType;          // QUOTE_CALCULATED
    private String aggregateId;        // quoteId or zoneCode
    private String payloadSummary;
    private String status;             // PENDING, PROCESSED
    private String consumersCompleted; // AUDIT,ANALYTICS,NOTIFICATIONS
    private Instant createdAt;
    private Instant processedAt;
}

