package com.surgedynamic.surgedynamic_backend.saas;

import com.surgedynamic.surgedynamic_backend.model.SurgeAuditLog;
import com.surgedynamic.surgedynamic_backend.model.TenantOrganization;
import com.surgedynamic.surgedynamic_backend.repository.SurgeAuditLogRepository;
import com.surgedynamic.surgedynamic_backend.repository.TenantOrganizationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Service
@RequiredArgsConstructor
public class TenantRateAndQuotaService {

    private final TenantOrganizationRepository orgRepo;
    private final SurgeAuditLogRepository auditRepo;
    private final TenantSaasService saasService;

    @Autowired(required = false)
    private StringRedisTemplate redis;

    private final Map<String, AtomicLong> localCounters = new ConcurrentHashMap<>();

    private long incrementCounter(String key, Duration ttl) {
        if (redis != null) {
            try {
                Long val = redis.opsForValue().increment(key);
                if (val != null && val == 1L) redis.expire(key, ttl);
                if (val != null) return val;
            } catch (Exception ignored) { }
        }
        return localCounters.computeIfAbsent(key, k -> new AtomicLong(0)).incrementAndGet();
    }

    private long readCounter(String key) {
        if (redis != null) {
            try {
                String v = redis.opsForValue().get(key);
                if (v != null) return Long.parseLong(v);
            } catch (Exception ignored) { }
        }
        AtomicLong c = localCounters.get(key);
        return c == null ? 0L : c.get();
    }

    // F36 Rate Limiting (per-second) + F37 Daily/Monthly Quotas
    public void checkAndConsume(TenantOrganization org) {
        long sec = Instant.now().getEpochSecond();
        String rlKey = "sd:rl:" + org.getOrgId() + ":" + sec;
        long currentRps = incrementCounter(rlKey, Duration.ofSeconds(2));
        if (currentRps > org.getRateLimitPerSec()) {
            throw new RateLimitExceededException("RATE_LIMIT_EXCEEDED",
                "Rate limit exceeded for " + org.getCompanyName() + " (" + org.getRateLimitPerSec() + " req/s)");
        }

        String dayStr = LocalDate.now(ZoneOffset.UTC).toString();
        String monthStr = dayStr.substring(0, 7);
        long dayUsed = incrementCounter("sd:quota:day:" + org.getOrgId() + ":" + dayStr, Duration.ofHours(26));
        if (dayUsed > org.getDailyQuota()) {
            throw new RateLimitExceededException("DAILY_QUOTA_EXCEEDED",
                "Daily quota exceeded (" + org.getDailyQuota() + " req/day)");
        }

        long monthUsed = incrementCounter("sd:quota:month:" + org.getOrgId() + ":" + monthStr, Duration.ofDays(32));
        if (monthUsed > org.getMonthlyQuota()) {
            throw new RateLimitExceededException("MONTHLY_QUOTA_EXCEEDED",
                "Monthly quota exceeded (" + org.getMonthlyQuota() + " req/month)");
        }
    }

    // F38: Tenant-Isolated Analytics Dashboard
    public Map<String, Object> getTenantAnalytics(String orgId, String authHeader) {
        saasService.authorize(authHeader, orgId, "READ_ANALYTICS");
        TenantOrganization org = orgRepo.findByOrgIdIgnoreCase(orgId)
            .orElseThrow(() -> new IllegalArgumentException("Organization not found: " + orgId));

        String dayStr = LocalDate.now(ZoneOffset.UTC).toString();
        String monthStr = dayStr.substring(0, 7);
        long dayUsed = readCounter("sd:quota:day:" + org.getOrgId() + ":" + dayStr);
        long monthUsed = readCounter("sd:quota:month:" + org.getOrgId() + ":" + monthStr);

        // Strict tenant isolation: only return logs belonging to this organization
        List<SurgeAuditLog> tenantLogs = auditRepo.findTop20ByOrderByCreatedAtDesc().stream()
            .filter(l -> org.getCompanyName().equalsIgnoreCase(l.getTenantOrg()))
            .toList();

        double avgLat = tenantLogs.isEmpty() ? 0.24 :
            Math.round(tenantLogs.stream().mapToDouble(SurgeAuditLog::getExecutionTimeMs).average().orElse(0.24) * 1000.0) / 1000.0;
        double avgSurge = tenantLogs.isEmpty() ? 1.0 :
            Math.round(tenantLogs.stream().mapToDouble(SurgeAuditLog::getSurgeMultiplier).average().orElse(1.0) * 100.0) / 100.0;

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("orgId", org.getOrgId());
        out.put("companyName", org.getCompanyName());
        out.put("planTier", org.getPlanTier());
        out.put("businessVertical", org.getBusinessVertical());
        out.put("maxSurgeCap", org.getMaxSurgeCap());
        out.put("quoteTtlSec", org.getQuoteTtlSec());
        out.put("rateLimitPerSec", org.getRateLimitPerSec());
        out.put("dailyUsed", dayUsed);
        out.put("dailyQuota", org.getDailyQuota());
        out.put("monthlyUsed", monthUsed);
        out.put("monthlyQuota", org.getMonthlyQuota());
        out.put("avgLatencyMs", avgLat);
        out.put("avgSurgeMultiplier", avgSurge);
        out.put("recentTenantLogs", tenantLogs);
        return out;
    }
}
