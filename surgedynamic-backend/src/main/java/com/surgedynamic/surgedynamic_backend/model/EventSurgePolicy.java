package com.surgedynamic.surgedynamic_backend.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "sd_event_surge_policies")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EventSurgePolicy {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String eventName;       // e.g., IPL Cricket Final, Coldplay Concert
    private String zoneCode;        // e.g., DOWNTOWN_HUB, AIRPORT_ZONE
    private double boostMultiplier; // e.g., +0.55x
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private boolean active;
}
