package com.surgedynamic.surgedynamic_backend.saas;

import com.surgedynamic.surgedynamic_backend.model.SaasApiCredential;
import com.surgedynamic.surgedynamic_backend.model.TenantOrganization;
import com.surgedynamic.surgedynamic_backend.repository.SaasApiCredentialRepository;
import com.surgedynamic.surgedynamic_backend.repository.TenantOrganizationRepository;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
public class ApiKeyGovernanceService {

    private static final SecureRandom RNG = new SecureRandom();
    private final SaasApiCredentialRepository credRepo;
    private final TenantOrganizationRepository orgRepo;
    private final TenantSaasService saasService;

    @Autowired(required = false)
    private StringRedisTemplate redis;

    public String sha256(String raw) {
        try {
            byte[] dig = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(dig);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 error", e);
        }
    }

    private String generatePlainKey() {
        byte[] b = new byte[20];
        RNG.nextBytes(b);
        return "sd_live_" + HexFormat.of().formatHex(b);
    }

    @PostConstruct
    public void seedDemoKey() {
        String demoPlain = "sd_live_enterprise_demo_2026";
        String hash = sha256(demoPlain);
        if (credRepo.findByKeyHash(hash).isEmpty()) {
            credRepo.save(SaasApiCredential.builder()
                .keyId("KEY-DEMO2026").orgId("ORG-QUICKRIDE").companyName("QuickRide Mobility")
                .label("Enterprise Primary").keyPrefix("sd_live_enterpri...")
                .keyHash(hash).status("ACTIVE").totalCalls(0L).createdAt(Instant.now()).build());
        }
    }

    // F30: Generate key, store SHA-256 hash, return plaintext ONCE
    public Map<String, Object> issueKey(String orgId, String label, String authHeader) {
        saasService.authorize(authHeader, orgId, "MANAGE_KEYS");
        TenantOrganization org = orgRepo.findByOrgIdIgnoreCase(orgId)
            .orElseThrow(() -> new IllegalArgumentException("Organization not found: " + orgId));

        String plain = generatePlainKey();
        String keyId = "KEY-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        SaasApiCredential saved = credRepo.save(SaasApiCredential.builder()
            .keyId(keyId).orgId(org.getOrgId()).companyName(org.getCompanyName())
            .label((label == null || label.isBlank()) ? "Production Key" : label.trim())
            .keyPrefix(plain.substring(0, 16) + "...")
            .keyHash(sha256(plain)).status("ACTIVE").totalCalls(0L).createdAt(Instant.now()).build());

        return Map.of("credential", saved, "plaintextApiKey", plain,
            "warning", "Copy plaintextApiKey now — only SHA-256 hash is stored in DB.");
    }

    // F31: Zero-Downtime Key Rotation with Grace Window
    public Map<String, Object> rotateKey(String orgId, String keyId, int graceMinutes, String authHeader) {
        saasService.authorize(authHeader, orgId, "MANAGE_KEYS");
        SaasApiCredential oldCred = credRepo.findByKeyIdAndOrgIdIgnoreCase(keyId, orgId)
            .orElseThrow(() -> new IllegalArgumentException("Key not found in tenant: " + keyId));
        if ("REVOKED".equals(oldCred.getStatus())) {
            throw new IllegalStateException("Cannot rotate a REVOKED key");
        }

        int grace = Math.max(1, Math.min(graceMinutes, 1440));
        oldCred.setStatus("ROTATING");
        oldCred.setGraceExpiresAt(Instant.now().plus(Duration.ofMinutes(grace)));
        credRepo.save(oldCred);
        evictCache(oldCred.getKeyHash());

        Map<String, Object> issued = issueKey(orgId, oldCred.getLabel() + " (Rotated)", authHeader);
        return Map.of("rotatedOldKeyId", oldCred.getKeyId(), "graceMinutes", grace,
            "graceExpiresAt", oldCred.getGraceExpiresAt().toString(),
            "newCredential", issued.get("credential"), "newPlaintextApiKey", issued.get("plaintextApiKey"));
    }

    // F32: Instant Key Revocation + Cache Eviction
    public SaasApiCredential revokeKey(String orgId, String keyId, String authHeader) {
        saasService.authorize(authHeader, orgId, "MANAGE_KEYS");
        SaasApiCredential cred = credRepo.findByKeyIdAndOrgIdIgnoreCase(keyId, orgId)
            .orElseThrow(() -> new IllegalArgumentException("Key not found in tenant: " + keyId));
        cred.setStatus("REVOKED");
        cred.setRevokedAt(Instant.now());
        SaasApiCredential saved = credRepo.save(cred);
        evictCache(saved.getKeyHash());
        return saved;
    }

    // F33: Resolve authoritative Tenant directly from API Key (anti-spoofing)
    public TenantOrganization authenticateApiKey(String rawApiKey) {
        if (rawApiKey == null || rawApiKey.isBlank()) {
            throw new SecurityException("MISSING_API_KEY");
        }
        String hash = sha256(rawApiKey.trim());
        SaasApiCredential cred = credRepo.findByKeyHash(hash)
            .orElseThrow(() -> new SecurityException("INVALID_API_KEY"));

        if ("REVOKED".equals(cred.getStatus())) {
            throw new SecurityException("REVOKED_API_KEY");
        }
        if ("ROTATING".equals(cred.getStatus()) && cred.getGraceExpiresAt() != null
                && !Instant.now().isBefore(cred.getGraceExpiresAt())) {
            cred.setStatus("REVOKED");
            credRepo.save(cred);
            throw new SecurityException("ROTATED_KEY_GRACE_EXPIRED");
        }

        return orgRepo.findByOrgIdIgnoreCase(cred.getOrgId())
            .orElseThrow(() -> new SecurityException("TENANT_ORG_INACTIVE"));
    }

    public List<SaasApiCredential> listKeys(String orgId, String authHeader) {
        saasService.authorize(authHeader, orgId, "READ_ANALYTICS");
        return credRepo.findByOrgIdIgnoreCaseOrderByCreatedAtDesc(orgId);
    }

    private void evictCache(String keyHash) {
        if (redis != null) {
            try { redis.delete("sd:apikey:" + keyHash); } catch (Exception ignored) { }
        }
    }
}

