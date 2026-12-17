package com.surgedynamic.surgedynamic_backend.saas;

import com.surgedynamic.surgedynamic_backend.model.OrgTeamMember;
import com.surgedynamic.surgedynamic_backend.model.TenantOrganization;
import com.surgedynamic.surgedynamic_backend.repository.OrgTeamMemberRepository;
import com.surgedynamic.surgedynamic_backend.repository.TenantOrganizationRepository;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
public class TenantSaasService {

    private final TenantOrganizationRepository orgRepo;
    private final OrgTeamMemberRepository memberRepo;

    @Value("${SURGEDYNAMIC_QUOTE_SECRET:dev-local-hmac-secret-change-in-prod}")
    private String authSecret;

    private static final Map<String, Set<String>> ROLE_PERMS = Map.of(
        "OWNER", Set.of("MANAGE_BILLING", "MANAGE_TEAM", "MANAGE_KEYS", "MANAGE_POLICIES", "READ_ANALYTICS"),
        "ADMIN", Set.of("MANAGE_TEAM", "MANAGE_KEYS", "MANAGE_POLICIES", "READ_ANALYTICS"),
        "DEVELOPER", Set.of("MANAGE_KEYS", "MANAGE_POLICIES", "READ_ANALYTICS"),
        "ANALYST", Set.of("READ_ANALYTICS")
    );

    @PostConstruct
    public void seedTenants() {
        if (orgRepo.count() == 0) {
            orgRepo.saveAll(List.of(
                TenantOrganization.builder().orgId("ORG-QUICKRIDE").companyName("QuickRide Mobility")
                    .businessVertical("BIKE_TAXI").planTier("ENTERPRISE").maxSurgeCap(3.0)
                    .quoteTtlSec(300).rateLimitPerSec(500).dailyQuota(500000).monthlyQuota(15000000)
                    .active(true).createdAt(Instant.now()).build(),
                TenantOrganization.builder().orgId("ORG-ZOMATOFLASH").companyName("ZomatoFlash Logistics")
                    .businessVertical("FOOD_DELIVERY").planTier("PRO").maxSurgeCap(1.8)
                    .quoteTtlSec(180).rateLimitPerSec(200).dailyQuota(100000).monthlyQuota(3000000)
                    .active(true).createdAt(Instant.now()).build(),
                TenantOrganization.builder().orgId("ORG-EVENTSWIFT").companyName("EventSwift Cab")
                    .businessVertical("COURIER").planTier("PRO").maxSurgeCap(2.5)
                    .quoteTtlSec(600).rateLimitPerSec(100).dailyQuota(100000).monthlyQuota(3000000)
                    .active(true).createdAt(Instant.now()).build()
            ));
        }
        if (memberRepo.count() == 0) {
            memberRepo.saveAll(List.of(
                OrgTeamMember.builder().orgId("ORG-QUICKRIDE").memberName("Aarav Sharma")
                    .email("owner@quickride.io").role("OWNER").status("ACTIVE").createdAt(Instant.now()).build(),
                OrgTeamMember.builder().orgId("ORG-QUICKRIDE").memberName("Riya Analyst")
                    .email("analyst@quickride.io").role("ANALYST").status("ACTIVE").createdAt(Instant.now()).build()
            ));
        }
    }

    private String hmac(String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(authSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("HMAC error", e);
        }
    }

    // F29: Stateless HMAC-signed Tenant Session Token
    public String issueSessionToken(String orgId, String email, String role) {
        long exp = Instant.now().plusSeconds(86400).getEpochSecond();
        String payload = orgId.toUpperCase() + "|" + email.toLowerCase() + "|" + role.toUpperCase() + "|" + exp;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(payload.getBytes(StandardCharsets.UTF_8))
            + "." + hmac(payload);
    }

    public Map<String, String> verifySessionToken(String token) {
        if (token == null || !token.contains(".")) throw new SecurityException("UNAUTHENTICATED_MISSING_TOKEN");
        String[] parts = token.trim().split("\\.", 2);
        String payload = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(hmac(payload).getBytes(StandardCharsets.UTF_8), parts[1].getBytes(StandardCharsets.UTF_8))) {
            throw new SecurityException("INVALID_TOKEN_SIGNATURE");
        }
        String[] fields = payload.split("\\|");
        if (fields.length != 4 || Instant.now().getEpochSecond() > Long.parseLong(fields[3])) {
            throw new SecurityException("SESSION_TOKEN_EXPIRED");
        }
        return Map.of("orgId", fields[0], "email", fields[1], "role", fields[2]);
    }

    // F34: RBAC + Tenant Isolation Guard
    public Map<String, String> authorize(String authHeader, String targetOrgId, String permission) {
        String raw = (authHeader != null && authHeader.startsWith("Bearer ")) ? authHeader.substring(7) : authHeader;
        Map<String, String> claims = verifySessionToken(raw);
        if (targetOrgId != null && !claims.get("orgId").equalsIgnoreCase(targetOrgId)) {
            throw new SecurityException("CROSS_TENANT_ACCESS_DENIED");
        }
        Set<String> allowed = ROLE_PERMS.getOrDefault(claims.get("role"), Set.of());
        if (!allowed.contains(permission)) {
            throw new SecurityException("RBAC_FORBIDDEN: Role " + claims.get("role") + " lacks " + permission);
        }
        return claims;
    }

    // F28: Company Registration
    public Map<String, Object> registerOrganization(Map<String, Object> req) {
        String name = String.valueOf(req.getOrDefault("companyName", "")).trim();
        String email = String.valueOf(req.getOrDefault("ownerEmail", "")).trim().toLowerCase();
        String ownerName = String.valueOf(req.getOrDefault("ownerName", "Founder")).trim();
        String vertical = String.valueOf(req.getOrDefault("businessVertical", "BIKE_TAXI")).toUpperCase();
        String plan = String.valueOf(req.getOrDefault("planTier", "FREE")).toUpperCase();

        if (name.isBlank() || email.isBlank()) throw new IllegalArgumentException("companyName and ownerEmail required");
        if (orgRepo.findByCompanyNameIgnoreCase(name).isPresent()) {
            throw new IllegalArgumentException("Company already registered: " + name);
        }

        String orgId = "ORG-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        TenantOrganization org = TenantOrganization.builder()
            .orgId(orgId).companyName(name).businessVertical(vertical).planTier(plan)
            .maxSurgeCap("FOOD_DELIVERY".equals(vertical) ? 1.8 : "COURIER".equals(vertical) ? 2.5 : 3.0)
            .quoteTtlSec("FOOD_DELIVERY".equals(vertical) ? 180 : "COURIER".equals(vertical) ? 600 : 300)
            .active(true).createdAt(Instant.now()).build();
        applyPlanLimits(org, plan);
        orgRepo.save(org);

        memberRepo.save(OrgTeamMember.builder()
            .orgId(orgId).memberName(ownerName).email(email).role("OWNER")
            .status("ACTIVE").createdAt(Instant.now()).build());

        String token = issueSessionToken(orgId, email, "OWNER");
        return Map.of("organization", org, "role", "OWNER", "sessionToken", token);
    }

    public Map<String, Object> login(String orgId, String email) {
        OrgTeamMember m = memberRepo.findByOrgIdIgnoreCaseAndEmailIgnoreCase(orgId, email)
            .orElseThrow(() -> new SecurityException("MEMBER_NOT_FOUND_IN_ORG"));
        String token = issueSessionToken(m.getOrgId(), m.getEmail(), m.getRole());
        return Map.of("orgId", m.getOrgId(), "email", m.getEmail(), "role", m.getRole(), "sessionToken", token);
    }

    // F39: Subscription Management
    public TenantOrganization updateSubscription(String orgId, String newPlan, String authHeader) {
        authorize(authHeader, orgId, "MANAGE_BILLING");
        TenantOrganization org = orgRepo.findByOrgIdIgnoreCase(orgId)
            .orElseThrow(() -> new IllegalArgumentException("Organization not found: " + orgId));
        applyPlanLimits(org, newPlan.toUpperCase());
        return orgRepo.save(org);
    }

        // F35: Custom Tenant Pricing Policy (Max Surge Cap, Quote TTL, Default Strategy)
    public TenantOrganization updateCustomPolicy(String orgId, Map<String, Object> req, String authHeader) {
        authorize(authHeader, orgId, "MANAGE_POLICIES");
        TenantOrganization org = orgRepo.findByOrgIdIgnoreCase(orgId)
            .orElseThrow(() -> new IllegalArgumentException("Organization not found: " + orgId));
        if (req.containsKey("maxSurgeCap")) {
            double cap = Double.parseDouble(String.valueOf(req.get("maxSurgeCap")));
            org.setMaxSurgeCap(Math.max(1.1, Math.min(cap, 5.0)));
        }
        if (req.containsKey("quoteTtlSec")) {
            int ttl = Integer.parseInt(String.valueOf(req.get("quoteTtlSec")));
            org.setQuoteTtlSec(Math.max(60, Math.min(ttl, 900)));
        }
        if (req.containsKey("businessVertical")) {
            org.setBusinessVertical(String.valueOf(req.get("businessVertical")).toUpperCase());
        }
        return orgRepo.save(org);
    }


    private void applyPlanLimits(TenantOrganization org, String plan) {
        org.setPlanTier(plan);
        switch (plan) {
            case "ENTERPRISE" -> { org.setRateLimitPerSec(500); org.setDailyQuota(500000); org.setMonthlyQuota(15000000); }
            case "PRO" -> { org.setRateLimitPerSec(200); org.setDailyQuota(100000); org.setMonthlyQuota(3000000); }
            default -> { org.setPlanTier("FREE"); org.setRateLimitPerSec(20); org.setDailyQuota(1000); org.setMonthlyQuota(30000); }
        }
    }

    // F40: Organization Team Management
    public List<OrgTeamMember> getTeam(String orgId, String authHeader) {
        authorize(authHeader, orgId, "READ_ANALYTICS");
        return memberRepo.findByOrgIdIgnoreCaseOrderByIdAsc(orgId);
    }

    public OrgTeamMember inviteOrUpdateMember(String orgId, Map<String, String> payload, String authHeader) {
        authorize(authHeader, orgId, "MANAGE_TEAM");
        String email = payload.getOrDefault("email", "").trim().toLowerCase();
        String name = payload.getOrDefault("memberName", "Team Member").trim();
        String role = payload.getOrDefault("role", "DEVELOPER").toUpperCase();
        if (!ROLE_PERMS.containsKey(role)) throw new IllegalArgumentException("Invalid role: " + role);

        OrgTeamMember member = memberRepo.findByOrgIdIgnoreCaseAndEmailIgnoreCase(orgId, email)
            .orElseGet(() -> OrgTeamMember.builder().orgId(orgId.toUpperCase()).email(email).createdAt(Instant.now()).build());
        member.setMemberName(name);
        member.setRole(role);
        member.setStatus("ACTIVE");
        return memberRepo.save(member);
    }

    public List<TenantOrganization> listAllOrgs() {
        return orgRepo.findAll();
    }
}
