package com.surgedynamic.surgedynamic_backend.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "sd_tamper_evident_audit")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TamperEvidentAuditRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String actionType;       // KILL_SWITCH, EMERGENCY_CAP, RULE_ROLLBACK, SHADOW_EVAL, DR_BACKUP
    private String actor;
    private String zoneCode;
    private String payloadSummary;
    private String previousHash;
    private String recordHash;       // SHA-256(previousHash + actionType + zoneCode + payloadSummary)
    private Instant createdAt;
}
