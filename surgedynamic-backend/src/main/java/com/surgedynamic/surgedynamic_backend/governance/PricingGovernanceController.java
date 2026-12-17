package com.surgedynamic.surgedynamic_backend.governance;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/governance")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class PricingGovernanceController {

    private final PricingGovernanceService govService;

    @GetMapping("/overview")
    public Map<String, Object> overview() {
        return govService.getGovernanceOverview();
    }

    @PostMapping("/kill-switch")
    public Map<String, Object> toggleKillSwitch(@RequestBody Map<String, Object> req) {
        boolean active = Boolean.parseBoolean(String.valueOf(req.getOrDefault("active", false)));
        String reason = String.valueOf(req.getOrDefault("reason", "Manual governance toggle"));
        String actor = String.valueOf(req.getOrDefault("actor", "owner@quickride.io"));
        return govService.setKillSwitch(active, reason, actor);
    }

    @PostMapping("/guardrails")
    public Map<String, Object> updateGuardrails(@RequestBody Map<String, Object> req) {
        Double emCap = req.get("emergencySurgeCap") != null && !String.valueOf(req.get("emergencySurgeCap")).isBlank()
            ? Double.parseDouble(String.valueOf(req.get("emergencySurgeCap"))) : null;
        Double fairMax = req.get("fairnessMaxMultiplier") != null
            ? Double.parseDouble(String.valueOf(req.get("fairnessMaxMultiplier"))) : null;
        Double disc = req.get("essentialTripDiscountPct") != null
            ? Double.parseDouble(String.valueOf(req.get("essentialTripDiscountPct"))) : null;
        return govService.updateGuardrails(emCap, fairMax, disc, "owner@quickride.io");
    }

    @PostMapping("/simulate")
    public Map<String, Object> simulate(@RequestBody Map<String, Object> req) {
        return govService.simulateStrategy(
            String.valueOf(req.getOrDefault("zoneCode", "INDORE_CENTRAL")),
            String.valueOf(req.getOrDefault("curve", "SIGMOID")),
            Double.parseDouble(String.valueOf(req.getOrDefault("baseFare", 55.0))),
            Double.parseDouble(String.valueOf(req.getOrDefault("maxCap", 2.6))),
            Integer.parseInt(String.valueOf(req.getOrDefault("demand", 160))),
            Integer.parseInt(String.valueOf(req.getOrDefault("supply", 30)))
        );
    }

    @PostMapping("/approvals")
    public Map<String, Object> submitApproval(@RequestBody Map<String, Object> req) {
        return govService.submitRuleApproval(
            String.valueOf(req.getOrDefault("zoneCode", "INDORE_CENTRAL")),
            Double.parseDouble(String.valueOf(req.getOrDefault("proposedMaxCap", 2.8))),
            Double.parseDouble(String.valueOf(req.getOrDefault("proposedBaseFare", 58.0))),
            String.valueOf(req.getOrDefault("actor", "analyst@quickride.io")),
            String.valueOf(req.getOrDefault("reason", "Demand shift adjustment"))
        );
    }

    @PostMapping("/approvals/{approvalId}/decide")
    public Map<String, Object> decideApproval(@PathVariable String approvalId, @RequestBody Map<String, Object> req) {
        boolean approve = Boolean.parseBoolean(String.valueOf(req.getOrDefault("approve", true)));
        return govService.decideRuleApproval(approvalId, approve, "owner@quickride.io");
    }

    @PostMapping("/rollback/{zoneCode}")
    public Map<String, Object> rollback(@PathVariable String zoneCode) {
        return govService.rollbackZoneRule(zoneCode, "owner@quickride.io");
    }

    @GetMapping("/audit/verify")
    public Map<String, Object> verifyAudit() {
        return govService.verifyAuditChainIntegrity();
    }

    @PostMapping("/privacy/retention")
    public Map<String, Object> retention(@RequestBody Map<String, Object> req) {
        int days = Integer.parseInt(String.valueOf(req.getOrDefault("retentionDays", 90)));
        return govService.runRetentionAndPrivacySweep(days, "owner@quickride.io");
    }

    @PostMapping("/dr/backup")
    public Map<String, Object> backup() {
        return govService.createDisasterRecoveryBackup("owner@quickride.io");
    }

    @PostMapping("/dr/restore")
    public Map<String, Object> restore() {
        return govService.restoreFromDisasterRecovery("owner@quickride.io");
    }
}