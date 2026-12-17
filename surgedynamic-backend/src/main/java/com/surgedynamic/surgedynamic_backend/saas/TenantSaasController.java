package com.surgedynamic.surgedynamic_backend.saas;

import com.surgedynamic.surgedynamic_backend.model.OrgTeamMember;
import com.surgedynamic.surgedynamic_backend.model.TenantOrganization;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/saas")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class TenantSaasController {

    private final TenantSaasService saasService;
    private final ApiKeyGovernanceService keyGovService;
    private final TenantRateAndQuotaService analyticsService;

    @GetMapping("/orgs")
    public List<TenantOrganization> listOrganizations() {
        return saasService.listAllOrgs();
    }

    @PostMapping("/register")
    public Map<String, Object> register(@RequestBody Map<String, Object> req) {
        return saasService.registerOrganization(req);
    }

    @PostMapping("/login")
    public Map<String, Object> login(@RequestBody Map<String, String> req) {
        return saasService.login(
            req.getOrDefault("orgId", "ORG-QUICKRIDE"),
            req.getOrDefault("email", "owner@quickride.io")
        );
    }

    @PostMapping("/orgs/{orgId}/subscription")
    public TenantOrganization changePlan(
            @PathVariable String orgId,
            @RequestBody Map<String, String> req,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        return saasService.updateSubscription(orgId, req.getOrDefault("planTier", "PRO"), auth);
    }

    @GetMapping("/orgs/{orgId}/team")
    public List<OrgTeamMember> listTeam(
            @PathVariable String orgId,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        return saasService.getTeam(orgId, auth);
    }

    @PostMapping("/orgs/{orgId}/team")
    public OrgTeamMember addMember(
            @PathVariable String orgId,
            @RequestBody Map<String, String> req,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        return saasService.inviteOrUpdateMember(orgId, req, auth);
    }

        @GetMapping("/orgs/{orgId}/keys")
    public List<?> listOrgKeys(
            @PathVariable String orgId,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        return keyGovService.listKeys(orgId, auth);
    }

    @PostMapping("/orgs/{orgId}/keys")
    public Map<String, Object> issueOrgKey(
            @PathVariable String orgId,
            @RequestBody(required = false) Map<String, String> req,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        String label = req != null ? req.getOrDefault("label", "Production Key") : "Production Key";
        return keyGovService.issueKey(orgId, label, auth);
    }

    @PostMapping("/orgs/{orgId}/keys/{keyId}/rotate")
    public Map<String, Object> rotateOrgKey(
            @PathVariable String orgId,
            @PathVariable String keyId,
            @RequestBody(required = false) Map<String, Object> req,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        int grace = req != null && req.get("graceMinutes") != null
            ? Integer.parseInt(String.valueOf(req.get("graceMinutes"))) : 15;
        return keyGovService.rotateKey(orgId, keyId, grace, auth);
    }

    @PostMapping("/orgs/{orgId}/keys/{keyId}/revoke")
    public Object revokeOrgKey(
            @PathVariable String orgId,
            @PathVariable String keyId,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        return keyGovService.revokeKey(orgId, keyId, auth);
    }

         @PostMapping("/orgs/{orgId}/policy")
    public TenantOrganization updatePolicy(
            @PathVariable String orgId,
            @RequestBody Map<String, Object> req,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        return saasService.updateCustomPolicy(orgId, req, auth);
    }

    @GetMapping("/orgs/{orgId}/analytics")
    public Map<String, Object> getAnalytics(
            @PathVariable String orgId,
            @RequestHeader(value = "Authorization", required = false) String auth) {
        return analyticsService.getTenantAnalytics(orgId, auth);
    }

    @ExceptionHandler(SecurityException.class)
    public ResponseEntity<Map<String, Object>> handleForbidden(SecurityException ex) {
        return ResponseEntity.status(403).body(Map.of("error", ex.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleBadReq(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
    }
}