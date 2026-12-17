package com.surgedynamic.surgedynamic_backend.security;

import com.surgedynamic.surgedynamic_backend.repository.SecurityAuditLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1/security")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class SecurityInfrastructureController {

    private final MultiAlgorithmRateLimiter rateLimiter;
    private final ApiSecurityGatewayFilter gatewayFilter;
    private final AesEncryptionAndScanService cryptoAndScan;
    private final SecurityAuditLogRepository auditRepo;

    @GetMapping("/overview")
    public Map<String, Object> getSecurityOverview() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("activeRateLimitAlgorithm", rateLimiter.getActiveAlgorithm().name());
        m.put("gatewayRateLimitPerSec", gatewayFilter.getGatewayRateLimitPerSec());
        m.put("ipAllowlists", gatewayFilter.getAllAllowlists());
        m.put("blockedAbuseIps", gatewayFilter.getBlockedAbuseIps());
        m.put("blockedEventsCount", auditRepo.countByOutcome("BLOCKED"));
        m.put("secretsPosture", cryptoAndScan.getSecretsPosture());
        m.put("dependencyScan", cryptoAndScan.scanDependencies());
        m.put("recentSecurityLogs", auditRepo.findTop25ByOrderByCreatedAtDesc());
        return m;
    }

    @PostMapping("/rate-limit/algorithm")
    public Map<String, Object> switchAlgorithm(@RequestBody Map<String, Object> req) {
        String alg = String.valueOf(req.getOrDefault("algorithm", "TOKEN_BUCKET"));
        rateLimiter.setActiveAlgorithm(alg);
        if (req.containsKey("limitPerSec")) {
            gatewayFilter.setGatewayRateLimitPerSec(Integer.parseInt(String.valueOf(req.get("limitPerSec"))));
        }
        return Map.of(
            "activeAlgorithm", rateLimiter.getActiveAlgorithm().name(),
            "limitPerSec", gatewayFilter.getGatewayRateLimitPerSec()
        );
    }

    @GetMapping("/rate-limit/compare")
    public List<Map<String, Object>> compareAlgorithms(
            @RequestParam(defaultValue = "25") int burst,
            @RequestParam(defaultValue = "10") int limitPerSec) {
        return rateLimiter.compareAlgorithms(burst, limitPerSec);
    }

    @PostMapping("/ip-allowlist")
    public Map<String, Object> configureAllowlist(@RequestBody Map<String, Object> req) {
        String tenant = String.valueOf(req.getOrDefault("tenantOrg", "QuickRide Mobility"));
        @SuppressWarnings("unchecked")
        List<String> ips = (List<String>) req.getOrDefault("allowedIps", List.of());
        gatewayFilter.setTenantIpAllowlist(tenant, ips);
        return Map.of("tenantOrg", tenant, "allowedIps", ips);
    }

    @PostMapping("/abuse/clear")
    public Map<String, Object> clearAbuseBlocks() {
        gatewayFilter.clearAbuseBlocks();
        return Map.of("cleared", true);
    }

    @PostMapping("/crypto/encrypt")
    public Map<String, String> encryptSample(@RequestBody Map<String, String> req) {
        String plain = req.getOrDefault("plaintext", "cust_9981_secret_ref");
        return cryptoAndScan.encryptAes256Gcm(plain);
    }

    @PostMapping("/crypto/decrypt")
    public Map<String, String> decryptSample(@RequestBody Map<String, String> req) {
        String plain = cryptoAndScan.decryptAes256Gcm(req.get("ivBase64"), req.get("ciphertextBase64"));
        return Map.of("decryptedPlaintext", plain);
    }
}
