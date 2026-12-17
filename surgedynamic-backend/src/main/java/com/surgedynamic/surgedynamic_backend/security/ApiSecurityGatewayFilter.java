package com.surgedynamic.surgedynamic_backend.security;

import com.surgedynamic.surgedynamic_backend.model.SecurityAuditLog;
import com.surgedynamic.surgedynamic_backend.repository.SecurityAuditLogRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

@Component
@RequiredArgsConstructor
public class ApiSecurityGatewayFilter extends OncePerRequestFilter {

    private final MultiAlgorithmRateLimiter rateLimiter;
    private final SecurityAuditLogRepository auditRepo;
    private final ObjectMapper mapper = new ObjectMapper();

    @Autowired(required = false)
    private StringRedisTemplate redis;

    // F82: Replay Attack Nonce Store (fallback when Redis offline)
    private final Map<String, Long> seenNonces = new ConcurrentHashMap<>();

    // F83: API Abuse Detection (suspicious strike counter & blocked IPs)
    private final Map<String, AtomicInteger> suspiciousStrikes = new ConcurrentHashMap<>();
    private final Set<String> blockedAbuseIps = ConcurrentHashMap.newKeySet();

    // F84: Enterprise IP Allowlisting per tenant (empty = all IPs allowed)
    private final Map<String, Set<String>> tenantIpAllowlist = new ConcurrentHashMap<>();

    private volatile int gatewayRateLimitPerSec = 120;

    public void setGatewayRateLimitPerSec(int limit) {
        this.gatewayRateLimitPerSec = Math.max(1, limit);
    }

    public int getGatewayRateLimitPerSec() { return gatewayRateLimitPerSec; }

        public void setTenantIpAllowlist(String tenantOrg, List<String> ips) {
        if (ips == null || ips.isEmpty()) tenantIpAllowlist.remove(tenantOrg);
        else {
            Set<String> set = ConcurrentHashMap.newKeySet(ips.size());
            set.addAll(ips);
            tenantIpAllowlist.put(tenantOrg, set);
        }
    }


    public Map<String, Set<String>> getAllAllowlists() { return tenantIpAllowlist; }

    public Set<String> getBlockedAbuseIps() { return blockedAbuseIps; }

    public void clearAbuseBlocks() {
        blockedAbuseIps.clear();
        suspiciousStrikes.clear();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {

        String path = req.getRequestURI();
        if (!path.startsWith("/api/v1/") || "OPTIONS".equalsIgnoreCase(req.getMethod())) {
            chain.doFilter(req, res);
            return;
        }

        String requestId = "REQ-" + ThreadLocalRandom.current().nextInt(1000, 9999);
        String clientIp = extractClientIp(req);
        String tenantOrg = Optional.ofNullable(req.getHeader("x-tenant-org")).filter(s -> !s.isBlank()).orElse("QuickRide Mobility");

        // F76 & F86: Gateway Request ID & Transport/Browser Security Headers
        res.setHeader("X-Request-Id", requestId);
        res.setHeader("X-Content-Type-Options", "nosniff");
        res.setHeader("X-Frame-Options", "DENY");
        res.setHeader("Strict-Transport-Security", "max-age=31536000; includeSubDomains");

        // Skip gateway blocks on security admin endpoints so admin can inspect/unblock
        if (path.startsWith("/api/v1/security/")) {
            chain.doFilter(req, res);
            return;
        }

        // 1) F83: API Abuse Shield Check
        if (blockedAbuseIps.contains(clientIp)) {
            writeStandardError(res, 429, "ABUSE_SHIELD_TRIGGERED",
                "Suspicious request pattern blocked by API Abuse Detector", requestId, 30,
                tenantOrg, clientIp, path);
            return;
        }

        // 2) F84: Enterprise IP Allowlisting Check
        Set<String> allowedIps = tenantIpAllowlist.get(tenantOrg);
        if (allowedIps != null && !allowedIps.isEmpty() && !allowedIps.contains(clientIp)) {
            recordStrike(clientIp);
            writeStandardError(res, 403, "IP_NOT_ALLOWLISTED",
                "Client IP " + clientIp + " is not in enterprise allowlist for " + tenantOrg, requestId, 0,
                tenantOrg, clientIp, path);
            return;
        }

        // 3) F82: Replay Attack Protection (when X-Request-Nonce or X-Request-Timestamp header is sent)
        String nonce = req.getHeader("X-Request-Nonce");
        String tsHeader = req.getHeader("X-Request-Timestamp");
        if (tsHeader != null && !tsHeader.isBlank()) {
            try {
                long reqEpochSec = Long.parseLong(tsHeader.trim());
                long skew = Math.abs(Instant.now().getEpochSecond() - reqEpochSec);
                if (skew > 60L) {
                    recordStrike(clientIp);
                    writeStandardError(res, 409, "REPLAY_TIMESTAMP_EXPIRED",
                        "Request timestamp outside +/-60s replay window (skew=" + skew + "s)", requestId, 0,
                        tenantOrg, clientIp, path);
                    return;
                }
            } catch (NumberFormatException nfe) {
                writeStandardError(res, 400, "INVALID_REQUEST_TIMESTAMP", "X-Request-Timestamp must be Unix epoch seconds", requestId, 0, tenantOrg, clientIp, path);
                return;
            }
        }
        if (nonce != null && !nonce.isBlank()) {
            if (isDuplicateNonce(tenantOrg + ":" + nonce.trim())) {
                recordStrike(clientIp);
                writeStandardError(res, 409, "REPLAY_ATTACK_BLOCKED",
                    "Duplicate request nonce detected — replay attack prevented", requestId, 0,
                    tenantOrg, clientIp, path);
                return;
            }
        }

        // 4) F78: Distributed Multi-Algorithm Rate Limiting
        var decision = rateLimiter.evaluate(tenantOrg, gatewayRateLimitPerSec);
        if (!decision.allowed()) {
            recordStrike(clientIp);
            writeStandardError(res, 429, "RATE_LIMIT_EXCEEDED",
                "Tenant request limit exceeded (" + decision.algorithm() + ")", requestId, decision.retryAfterSeconds(),
                tenantOrg, clientIp, path);
            return;
        }

        chain.doFilter(req, res);

        if (res.getStatus() == 401 || res.getStatus() == 403) {
            recordStrike(clientIp);
            logSecurityEvent(requestId, tenantOrg, clientIp, path, "AUTH_REJECTED_" + res.getStatus(), "BLOCKED", "HTTP " + res.getStatus());
        }
    }

    private boolean isDuplicateNonce(String compositeNonce) {
        if (redis != null) {
            try {
                Boolean fresh = redis.opsForValue().setIfAbsent("sd:nonce:" + compositeNonce, "1", Duration.ofSeconds(120));
                if (fresh != null) return !fresh;
            } catch (Exception ignored) { }
        }
        long now = System.currentTimeMillis();
        seenNonces.entrySet().removeIf(e -> now - e.getValue() > 120_000L);
        return seenNonces.putIfAbsent(compositeNonce, now) != null;
    }

    private void recordStrike(String clientIp) {
        if (suspiciousStrikes.computeIfAbsent(clientIp, k -> new AtomicInteger(0)).incrementAndGet() >= 4) {
            blockedAbuseIps.add(clientIp);
        }
    }

    private String extractClientIp(HttpServletRequest req) {
        String fwd = req.getHeader("X-Forwarded-For");
        if (fwd != null && !fwd.isBlank()) return fwd.split(",")[0].trim();
        return req.getRemoteAddr();
    }

    private void writeStandardError(HttpServletResponse res, int status, String code, String message,
                                    String requestId, int retryAfter, String tenantOrg, String ip, String path) throws IOException {
        logSecurityEvent(requestId, tenantOrg, ip, path, code, "BLOCKED", message);
        res.setStatus(status);
        res.setContentType("application/json");
        if (retryAfter > 0) res.setHeader("Retry-After", String.valueOf(retryAfter));
        Map<String, Object> err = new LinkedHashMap<>();
        err.put("errorCode", code);
        err.put("message", message);
        err.put("requestId", requestId);
        err.put("retryAfterSeconds", retryAfter);
        res.getWriter().write(mapper.writeValueAsString(err));
    }

    private void logSecurityEvent(String reqId, String tenant, String ip, String path, String type, String outcome, String details) {
        try {
            auditRepo.save(SecurityAuditLog.builder()
                .requestId(reqId).tenantOrg(tenant).clientIp(ip).endpoint(path)
                .eventType(type).algorithm(rateLimiter.getActiveAlgorithm().name())
                .outcome(outcome).details(details).createdAt(Instant.now()).build());
        } catch (Exception ignored) { }
    }
}
