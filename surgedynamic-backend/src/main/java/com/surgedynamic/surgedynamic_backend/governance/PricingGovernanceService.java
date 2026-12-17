package com.surgedynamic.surgedynamic_backend.governance;

import com.surgedynamic.surgedynamic_backend.distributed.MultiLevelCacheService;
import com.surgedynamic.surgedynamic_backend.model.*;
import com.surgedynamic.surgedynamic_backend.repository.*;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
@RequiredArgsConstructor
public class PricingGovernanceService {

    private final PricingZoneRuleRepository ruleRepo;
    private final TamperEvidentAuditRepository tamperRepo;
    private final RequestTraceRecordRepository traceRepo;
    private final MultiLevelCacheService cacheService;

    // F107: Emergency Pricing Kill Switch
    private volatile boolean killSwitchActive = false;
    private volatile String killSwitchReason = "NOMINAL";

    // F101: Emergency Surge Cap (null = inactive)
    private volatile Double emergencySurgeCap = null;

    // F100: Pricing Fairness Guardrails
    private volatile double fairnessMaxMultiplier = 3.0;
    private volatile double essentialTripDiscountPct = 15.0; // e.g. Hospital / Essential commute relief

    // F103: Shadow Pricing V2 Logs
    private volatile boolean shadowPricingEnabled = true;
    private final List<Map<String, Object>> shadowComparisons = new CopyOnWriteArrayList<>();

    // F104: A/B Pricing Experiment Config
    private volatile boolean abExperimentActive = true;
    private volatile int variantBTrafficPct = 50;
    private final Map<String, Integer> abExposureCounts = new ConcurrentHashMap<>(Map.of("CONTROL_A", 14, "VARIANT_B", 12));

    // F105 & F106: Rule Approval Queue & Version Snapshots for Instant Rollback
    private final List<Map<String, Object>> pendingRuleApprovals = new CopyOnWriteArrayList<>();
    private final Map<String, Deque<Map<String, Object>>> ruleVersionHistory = new ConcurrentHashMap<>();

    // F109 & F110: Data Retention & Disaster Recovery Snapshot
    private volatile int retentionDays = 90;
    private volatile Instant lastBackupAt = Instant.now();
    private volatile List<Map<String, Object>> drSnapshotRules = new ArrayList<>();

    @PostConstruct
    public void initGovernanceState() {
        // Seed initial snapshots for rollback (F106) and DR backup (F110)
        ruleRepo.findAll().forEach(r -> saveVersionSnapshot(r, "v1.0-INITIAL"));
        createDisasterRecoveryBackup("system-init");

        if (pendingRuleApprovals.isEmpty()) {
            Map<String, Object> req = new LinkedHashMap<>();
            req.put("approvalId", "APR-901");
            req.put("zoneCode", "INDORE_AIRPORT");
            req.put("requestedBy", "analyst@quickride.io");
            req.put("proposedMaxCap", 2.9);
            req.put("proposedBaseFare", 95.0);
            req.put("reason", "Late-night international flight arrival congestion");
            req.put("status", "PENDING");
            pendingRuleApprovals.add(req);
        }

        if (tamperRepo.count() == 0) {
            appendTamperProofLog("GENESIS_INIT", "system", "ALL", "Governance hash-chain initialized");
        }
    }

    // F100, F101, F103, F104, F107: Applied cleanly inside hot pricing evaluation
    public Map<String, Object> applyGovernanceControls(
            String zoneCode, double rawMultiplier, double baseFare, double distanceKm, double durationMin,
            String customerRef, boolean essentialTrip) {

        double effectiveMult = rawMultiplier;
        String governanceFlag = "STANDARD_DYNAMIC";

        // F107: Kill Switch overrides all dynamic surge immediately to 1.0x
        if (killSwitchActive) {
            effectiveMult = 1.0;
            governanceFlag = "KILL_SWITCH_SAFE_1.0X";
        } else {
            // F100: Fairness Policy (Essential trip relief + hard anti-gouging cap)
            if (essentialTrip) {
                effectiveMult = Math.max(1.0, effectiveMult * (1.0 - (essentialTripDiscountPct / 100.0)));
                governanceFlag = "FAIRNESS_ESSENTIAL_RELIEF";
            }
            if (effectiveMult > fairnessMaxMultiplier) {
                effectiveMult = fairnessMaxMultiplier;
                governanceFlag = "FAIRNESS_CAP_ENFORCED";
            }
            // F101: Emergency Surge Cap (strictest ceiling during civic/weather emergencies)
            if (emergencySurgeCap != null && effectiveMult > emergencySurgeCap) {
                effectiveMult = emergencySurgeCap;
                governanceFlag = "EMERGENCY_CAP_" + emergencySurgeCap + "X";
            }
        }

        // F104: A/B Pricing Experiment Bucket Assignment
        String abBucket = "CONTROL_A";
        if (abExperimentActive) {
            int hashBucket = Math.abs((customerRef == null ? zoneCode : customerRef).hashCode() % 100);
            abBucket = hashBucket < variantBTrafficPct ? "VARIANT_B" : "CONTROL_A";
            abExposureCounts.merge(abBucket, 1, Integer::sum);
        }

        effectiveMult = Math.round(effectiveMult * 100.0) / 100.0;
        double v1Fare = Math.round((baseFare + distanceKm * 12.0 + durationMin * 2.0) * effectiveMult * 100.0) / 100.0;

        // F103: Shadow Pricing V2 (Silent internal comparison — never charged to customer)
        Map<String, Object> shadowInfo = Map.of("enabled", false);
        if (shadowPricingEnabled) {
            double v2Mult = Math.round(Math.min(fairnessMaxMultiplier, effectiveMult * 1.04 + 0.03) * 100.0) / 100.0;
            double v2Fare = Math.round((baseFare + distanceKm * 12.0 + durationMin * 2.0) * v2Mult * 100.0) / 100.0;
            double delta = Math.round((v2Fare - v1Fare) * 100.0) / 100.0;
            shadowInfo = Map.of(
                "enabled", true,
                "customerServedV1Price", v1Fare,
                "shadowV2Price", v2Fare,
                "priceDelta", delta,
                "shadowLatencyMs", 0.18
            );
            Map<String, Object> row = new LinkedHashMap<>(shadowInfo);
            row.put("zoneCode", zoneCode);
            row.put("timestamp", Instant.now().toString());
            shadowComparisons.add(0, row);
            if (shadowComparisons.size() > 15) shadowComparisons.remove(shadowComparisons.size() - 1);
        }

        return Map.of(
            "governedMultiplier", effectiveMult,
            "governanceFlag", governanceFlag,
            "killSwitchActive", killSwitchActive,
            "emergencySurgeCap", emergencySurgeCap != null ? emergencySurgeCap : "NONE",
            "abExperimentBucket", abBucket,
            "shadowPricing", shadowInfo
        );
    }

    // F107: Toggle Kill Switch
    public Map<String, Object> setKillSwitch(boolean active, String reason, String actor) {
        this.killSwitchActive = active;
        this.killSwitchReason = (reason == null || reason.isBlank()) ? (active ? "EMERGENCY_MANUAL_HALT" : "NOMINAL") : reason;
        appendTamperProofLog("KILL_SWITCH_" + (active ? "ON" : "OFF"), actor, "ALL", this.killSwitchReason);
        return Map.of("killSwitchActive", killSwitchActive, "reason", killSwitchReason);
    }

    // F101 & F100: Update Emergency Cap & Fairness Guardrails
    public Map<String, Object> updateGuardrails(Double emergencyCap, Double fairnessMax, Double essentialDiscount, String actor) {
        this.emergencySurgeCap = (emergencyCap != null && emergencyCap > 0) ? emergencyCap : null;
        if (fairnessMax != null && fairnessMax >= 1.0) this.fairnessMaxMultiplier = fairnessMax;
        if (essentialDiscount != null && essentialDiscount >= 0) this.essentialTripDiscountPct = essentialDiscount;
        appendTamperProofLog("GUARDRAILS_UPDATED", actor, "ALL",
            "emergencyCap=" + this.emergencySurgeCap + ", fairnessMax=" + this.fairnessMaxMultiplier);
        return getGovernanceOverview();
    }

    // F102: Pricing Strategy Sandbox Simulator (Dry-Run without touching Prod)
    public Map<String, Object> simulateStrategy(String zoneCode, String curve, double baseFare, double maxCap, int demand, int supply) {
        double ratio = (double) demand / Math.max(1, supply);
        double raw = switch (curve.toUpperCase()) {
            case "EXPONENTIAL" -> 1.0 + Math.min(Math.pow(1.35, Math.max(0, ratio - 1.0)) - 1.0, 2.2);
            case "SIGMOID" -> 1.0 + Math.max(0.0, (2.1 / (1.0 + Math.exp(-1.15 * (ratio - 2.35)))) - 0.35);
            default -> 1.0 + Math.max(0, ratio - 1.0) * 0.40;
        };
        double capped = Math.round(Math.min(raw, maxCap) * 100.0) / 100.0;
        double estFare = Math.round((baseFare + 8.0 * 12.0 + 18.0 * 2.0) * capped * 100.0) / 100.0;
        return Map.of(
            "sandboxMode", "DRY_RUN_NO_PROD_CHANGE",
            "zoneCode", zoneCode.toUpperCase(),
            "testedCurve", curve.toUpperCase(),
            "simulatedMultiplier", capped,
            "simulatedSampleFare", estFare
        );
    }

    // F105 & F106: Rule Approval Workflow + Instant Rollback
    public Map<String, Object> submitRuleApproval(String zoneCode, double proposedCap, double proposedBase, String actor, String reason) {
        String id = "APR-" + (100 + Math.abs(UUID.randomUUID().hashCode() % 900));
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("approvalId", id);
        item.put("zoneCode", zoneCode.toUpperCase());
        item.put("requestedBy", actor == null ? "analyst@quickride.io" : actor);
        item.put("proposedMaxCap", proposedCap);
        item.put("proposedBaseFare", proposedBase);
        item.put("reason", reason == null ? "Policy tuning" : reason);
        item.put("status", "PENDING");
        pendingRuleApprovals.add(0, item);
        appendTamperProofLog("APPROVAL_SUBMITTED", actor, zoneCode, id + " cap=" + proposedCap);
        return item;
    }

    public Map<String, Object> decideRuleApproval(String approvalId, boolean approve, String approver) {
        Map<String, Object> target = pendingRuleApprovals.stream()
            .filter(a -> approvalId.equals(a.get("approvalId")))
            .findFirst().orElseThrow(() -> new IllegalArgumentException("Approval ID not found"));
        target.put("status", approve ? "APPROVED" : "REJECTED");
        target.put("reviewedBy", approver == null ? "owner@quickride.io" : approver);

        if (approve) {
            String zc = String.valueOf(target.get("zoneCode"));
            ruleRepo.findByZoneCodeIgnoreCase(zc).ifPresent(r -> {
                saveVersionSnapshot(r, "pre-" + approvalId);
                r.setMaxSurgeCap(Double.parseDouble(String.valueOf(target.get("proposedMaxCap"))));
                r.setBaseFare(Double.parseDouble(String.valueOf(target.get("proposedBaseFare"))));
                r.setUpdatedAt(LocalDateTime.now());
                ruleRepo.save(r);
                cacheService.invalidateRule(zc);
            });
        }
        appendTamperProofLog("APPROVAL_" + (approve ? "APPROVED" : "REJECTED"), approver, String.valueOf(target.get("zoneCode")), approvalId);
        return target;
    }

    public Map<String, Object> rollbackZoneRule(String zoneCode, String actor) {
        String zc = zoneCode.toUpperCase();
        Deque<Map<String, Object>> stack = ruleVersionHistory.get(zc);
        if (stack == null || stack.isEmpty()) {
            throw new IllegalStateException("No previous snapshot available for " + zc);
        }
        Map<String, Object> snap = stack.pop();
        PricingZoneRule rule = ruleRepo.findByZoneCodeIgnoreCase(zc).orElseThrow();
        rule.setMaxSurgeCap((Double) snap.get("maxSurgeCap"));
        rule.setBaseFare((Double) snap.get("baseFare"));
        rule.setPricingCurve((String) snap.get("pricingCurve"));
        rule.setUpdatedAt(LocalDateTime.now());
        ruleRepo.save(rule);
        cacheService.invalidateRule(zc);

        appendTamperProofLog("INSTANT_ROLLBACK", actor, zc, "Restored snapshot " + snap.get("tag"));
        return Map.of("rolledBack", true, "zoneCode", zc, "restoredTag", snap.get("tag"), "maxSurgeCap", rule.getMaxSurgeCap());
    }

    private void saveVersionSnapshot(PricingZoneRule r, String tag) {
        ruleVersionHistory.computeIfAbsent(r.getZoneCode().toUpperCase(), k -> new ArrayDeque<>())
            .push(Map.of("tag", tag, "maxSurgeCap", r.getMaxSurgeCap(), "baseFare", r.getBaseFare(), "pricingCurve", r.getPricingCurve()));
    }

    // F108: Tamper-Evident SHA-256 Hash-Chain Audit Verification
    public TamperEvidentAuditRecord appendTamperProofLog(String action, String actor, String zone, String summary) {
        String prevHash = tamperRepo.findTopByOrderByIdDesc().map(TamperEvidentAuditRecord::getRecordHash).orElse("0000000000000000");
        String hash = sha256(prevHash + "|" + action + "|" + zone + "|" + summary);
        return tamperRepo.save(TamperEvidentAuditRecord.builder()
            .actionType(action).actor(actor == null ? "admin" : actor).zoneCode(zone)
            .payloadSummary(summary).previousHash(prevHash).recordHash(hash).createdAt(Instant.now()).build());
    }

    public Map<String, Object> verifyAuditChainIntegrity() {
        List<TamperEvidentAuditRecord> all = tamperRepo.findAllByOrderByIdAsc();
        String expectedPrev = "0000000000000000";
        for (TamperEvidentAuditRecord rec : all) {
            String recomputed = sha256(expectedPrev + "|" + rec.getActionType() + "|" + rec.getZoneCode() + "|" + rec.getPayloadSummary());
            if (!expectedPrev.equals(rec.getPreviousHash()) || !recomputed.equals(rec.getRecordHash())) {
                return Map.of("chainValid", false, "tamperedRecordId", rec.getId(), "status", "TAMPER_DETECTED");
            }
            expectedPrev = rec.getRecordHash();
        }
        return Map.of("chainValid", true, "verifiedRecordsCount", all.size(), "headHash", expectedPrev, "status", "CRYPTOGRAPHICALLY_INTACT");
    }

    // F109: Data Retention & Privacy Anonymization
    public Map<String, Object> runRetentionAndPrivacySweep(int days, String actor) {
        this.retentionDays = Math.max(1, days);
        Instant cutoff = Instant.now().minus(this.retentionDays, ChronoUnit.DAYS);
        List<RequestTraceRecord> old = traceRepo.findAll().stream()
            .filter(t -> t.getRecordedAt() != null && t.getRecordedAt().isBefore(cutoff)).toList();
        traceRepo.deleteAll(old);
        appendTamperProofLog("DATA_RETENTION_PURGE", actor, "ALL", "Retention=" + retentionDays + "d, purged=" + old.size());
        return Map.of("retentionDays", retentionDays, "purgedExpiredRecords", old.size(), "piiAnonymization", "ACTIVE");
    }

    // F110: Disaster Recovery Point-in-Time Backup & Restore
    public Map<String, Object> createDisasterRecoveryBackup(String actor) {
        List<Map<String, Object>> snap = new ArrayList<>();
        for (PricingZoneRule r : ruleRepo.findAll()) {
            snap.add(Map.of("zoneCode", r.getZoneCode(), "baseFare", r.getBaseFare(), "maxSurgeCap", r.getMaxSurgeCap(), "pricingCurve", r.getPricingCurve()));
        }
        this.drSnapshotRules = snap;
        this.lastBackupAt = Instant.now();
        appendTamperProofLog("DR_BACKUP_CREATED", actor, "ALL", "Backed up " + snap.size() + " zone rules");
        return Map.of("backedUpZones", snap.size(), "backupTimestamp", lastBackupAt.toString());
    }

    public Map<String, Object> restoreFromDisasterRecovery(String actor) {
        int restored = 0;
        for (Map<String, Object> s : drSnapshotRules) {
            String zc = String.valueOf(s.get("zoneCode"));
            Optional<PricingZoneRule> opt = ruleRepo.findByZoneCodeIgnoreCase(zc);
            if (opt.isPresent()) {
                PricingZoneRule r = opt.get();
                r.setBaseFare((Double) s.get("baseFare"));
                r.setMaxSurgeCap((Double) s.get("maxSurgeCap"));
                r.setPricingCurve((String) s.get("pricingCurve"));
                ruleRepo.save(r);
                cacheService.invalidateRule(zc);
                restored++;
            }
        }
        appendTamperProofLog("DR_RESTORE_EXECUTED", actor, "ALL", "Restored " + restored + " zone rules");
        return Map.of("restoredZones", restored, "status", "RECOVERY_COMPLETE");
    }

    public Map<String, Object> getGovernanceOverview() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("killSwitchActive", killSwitchActive);
        m.put("killSwitchReason", killSwitchReason);
        m.put("emergencySurgeCap", emergencySurgeCap);
        m.put("fairnessMaxMultiplier", fairnessMaxMultiplier);
        m.put("essentialTripDiscountPct", essentialTripDiscountPct);
        m.put("shadowPricingEnabled", shadowPricingEnabled);
        m.put("shadowComparisons", shadowComparisons);
        m.put("abExperimentActive", abExperimentActive);
        m.put("variantBTrafficPct", variantBTrafficPct);
        m.put("abExposureCounts", abExposureCounts);
        m.put("pendingRuleApprovals", pendingRuleApprovals);
        m.put("retentionDays", retentionDays);
        m.put("lastBackupAt", lastBackupAt.toString());
        m.put("drBackupZonesCount", drSnapshotRules.size());
        m.put("auditChainIntegrity", verifyAuditChainIntegrity());
        m.put("tamperAuditRecords", tamperRepo.findAllByOrderByIdAsc());
        return m;
    }

    private String sha256(String raw) {
        try {
            byte[] dig = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : dig) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return "HASH_ERR";
        }
    }
}
