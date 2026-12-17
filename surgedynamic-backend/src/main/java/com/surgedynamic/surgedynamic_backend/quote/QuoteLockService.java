package com.surgedynamic.surgedynamic_backend.quote;

import com.surgedynamic.surgedynamic_backend.model.PriceLockQuote;
import com.surgedynamic.surgedynamic_backend.model.QuoteLifecycleEvent;
import com.surgedynamic.surgedynamic_backend.repository.PriceLockQuoteRepository;
import com.surgedynamic.surgedynamic_backend.repository.QuoteLifecycleEventRepository;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.scheduling.annotation.Scheduled;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
public class QuoteLockService {

    private static final SecureRandom RNG = new SecureRandom();
    private final PriceLockQuoteRepository quoteRepo;
        private final QuoteLifecycleEventRepository eventRepo;

    private void recordEvent(String quoteId, String tenantOrg, String type, String detail) {
        eventRepo.save(QuoteLifecycleEvent.builder()
            .quoteId(quoteId).tenantOrg(tenantOrg).eventType(type)
            .detail(detail).occurredAt(Instant.now()).build());
    }


    @Autowired(required = false)
    private StringRedisTemplate redis;

    @Value("${SURGEDYNAMIC_QUOTE_SECRET:dev-local-hmac-secret-change-in-prod}")
    private String hmacSecret;

    public String nextQuoteId() {
        byte[] bytes = new byte[16];
        RNG.nextBytes(bytes);
        return "QTE-" + HexFormat.of().withUpperCase().formatHex(bytes);
    }

    public int resolveLockSeconds(String businessType, Integer overrideSec) {
        int base = switch (String.valueOf(businessType).toUpperCase()) {
            case "FOOD_DELIVERY" -> 180;
            case "COURIER" -> 600;
            case "LOGISTICS" -> 900;
            default -> 300;
        };
        int chosen = (overrideSec != null) ? overrideSec : base;
        return Math.max(60, Math.min(chosen, 900));
    }

    public String sha256(String raw) {
        try {
            byte[] dig = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(dig);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public String sign(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(hmacSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("HMAC unavailable", e);
        }
    }

    public String canonicalBinding(String tenantOrg, String zoneCode, String businessType,
                                   String customerRef, String tripFingerprint) {
        String cust = customerRef == null ? "" : customerRef.trim();
        String trip = tripFingerprint == null ? "" : tripFingerprint.trim();
        return sha256(tenantOrg + "|" + zoneCode + "|" + businessType + "|" + cust + "|" + trip);
    }

    private String canonicalSignPayload(PriceLockQuote q) {
        return q.getQuoteId() + "|" + q.getTenantOrg() + "|" + q.getLockedPrice().toPlainString()
            + "|" + q.getCurrency() + "|" + q.getPolicyVersion() + "|" + q.getBindingHash();
    }

    public PriceLockQuote issueLock(String tenantOrg, String zoneCode, String businessType,
                                    BigDecimal lockedPrice, String currency,
                                    String policyVersion, Integer overrideSec) {
        return issueLock(tenantOrg, zoneCode, businessType, lockedPrice, currency,
            policyVersion, overrideSec, 1.0, "", "");
    }

    public PriceLockQuote issueLock(String tenantOrg, String zoneCode, String businessType,
                                    BigDecimal lockedPrice, String currency, String policyVersion,
                                    Integer overrideSec, double appliedMultiplier,
                                    String customerRef, String tripFingerprint) {
        int ttlSec = resolveLockSeconds(businessType, overrideSec);
        Instant now = Instant.now();
        Instant exp = now.plusSeconds(ttlSec);
        String qid = nextQuoteId();
        String cust = customerRef == null ? "" : customerRef.trim();
        String bindHash = canonicalBinding(tenantOrg, zoneCode, businessType, cust, tripFingerprint);

        PriceLockQuote draft = PriceLockQuote.builder()
            .quoteId(qid).tenantOrg(tenantOrg).zoneCode(zoneCode).businessType(businessType)
            .lockedPrice(lockedPrice).currency(currency).policyVersion(policyVersion)
            .appliedMultiplier(appliedMultiplier).customerRef(cust).bindingHash(bindHash)
            .status("ACTIVE").createdAt(now).expiresAt(exp).build();
        draft.setSignature(sign(canonicalSignPayload(draft)));

        PriceLockQuote saved = quoteRepo.save(draft);
        recordEvent(saved.getQuoteId(), tenantOrg, "QUOTE_CREATED", lockedPrice + " " + currency + " @ " + policyVersion);

        if (redis != null) {
            try {
                redis.opsForValue().set("sd:quote:" + saved.getQuoteId(), "ACTIVE", Duration.ofSeconds(ttlSec));
            } catch (Exception e) {
                System.err.println("REDIS_WRITE_ERR: " + e.getClass().getSimpleName() + " - " + e.getMessage());
            }
        }
        return saved;
    }

    public Map<String, Object> verify(String quoteId, String tenantOrg) {
        Optional<PriceLockQuote> opt = quoteRepo.findByQuoteId(quoteId.trim().toUpperCase());
        if (opt.isEmpty()) return Map.of("status", "NOT_FOUND", "quoteId", quoteId);

        PriceLockQuote q = opt.get();
        if (!q.getTenantOrg().equalsIgnoreCase(tenantOrg)) {
            return Map.of("status", "FORBIDDEN", "quoteId", q.getQuoteId());
        }

        Instant now = Instant.now();
        String status = q.getStatus();
        long rem = 0;
                     if ("ACTIVE".equals(status)) {
            if (!now.isBefore(q.getExpiresAt())) {
                status = "EXPIRED";
                if (!eventRepo.existsByQuoteIdAndEventType(q.getQuoteId(), "QUOTE_EXPIRED")) {
                    recordEvent(q.getQuoteId(), q.getTenantOrg(), "QUOTE_EXPIRED", "authoritative expiresAt passed");
                }
            } else {
                rem = Duration.between(now, q.getExpiresAt()).getSeconds();
            }
        }

        

        String redisState = "DISABLED";
        if (redis != null) {
            try {
                Long ttl = redis.getExpire("sd:quote:" + q.getQuoteId());
                redisState = (ttl != null && ttl > 0) ? "HIT_TTL_" + ttl + "s" : "MISS";
            } catch (Exception e) {
                redisState = "ERROR_" + e.getClass().getSimpleName();
            }
        }

        boolean sigOk = MessageDigest.isEqual(
            sign(canonicalSignPayload(q)).getBytes(StandardCharsets.UTF_8),
            String.valueOf(q.getSignature()).getBytes(StandardCharsets.UTF_8)
        );

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("quoteId", q.getQuoteId());
        out.put("status", status);
        out.put("lockedPrice", q.getLockedPrice());
        out.put("currency", q.getCurrency());
        out.put("appliedMultiplier", q.getAppliedMultiplier());
        out.put("policyVersion", q.getPolicyVersion());
        out.put("remainingSeconds", rem);
        out.put("expiresAt", q.getExpiresAt().toString());
        out.put("signatureValid", sigOk);
        out.put("redisState", redisState);
        return out;
    }

    @Transactional
    public Map<String, Object> redeem(String quoteId, String tenantOrg, String customerRef, String tripFingerprint) {
        String id = quoteId.trim().toUpperCase();
        Optional<PriceLockQuote> opt = quoteRepo.findByQuoteId(id);
        if (opt.isEmpty()) return Map.of("redeemed", false, "status", "NOT_FOUND", "quoteId", id);

        PriceLockQuote q = opt.get();
        if (!q.getTenantOrg().equalsIgnoreCase(tenantOrg)) {
            return Map.of("redeemed", false, "status", "FORBIDDEN", "quoteId", id);
        }

        // F26: Server HMAC + binding check; client amount kabhi accept nahi hota
        String expectedSig = sign(canonicalSignPayload(q));
        if (!MessageDigest.isEqual(expectedSig.getBytes(StandardCharsets.UTF_8),
                String.valueOf(q.getSignature()).getBytes(StandardCharsets.UTF_8))) {
            return Map.of("redeemed", false, "status", "QUOTE_TAMPERED", "quoteId", id);
        }
        if (q.getCustomerRef() != null && !q.getCustomerRef().isBlank()) {
            String supplied = customerRef == null ? "" : customerRef.trim();
            if (!q.getCustomerRef().equals(supplied)) {
                return Map.of("redeemed", false, "status", "QUOTE_BINDING_MISMATCH", "quoteId", id);
            }
        }
        if (tripFingerprint != null && !tripFingerprint.isBlank()) {
            String checkHash = canonicalBinding(q.getTenantOrg(), q.getZoneCode(), q.getBusinessType(),
                q.getCustomerRef(), tripFingerprint);
            if (!checkHash.equals(q.getBindingHash())) {
                return Map.of("redeemed", false, "status", "QUOTE_BINDING_MISMATCH", "quoteId", id);
            }
        }

        // F20 + F21: Atomic conditional UPDATE
        int updated = quoteRepo.atomicRedeem(id, tenantOrg, Instant.now());
        if (updated == 1) {
        recordEvent(id, tenantOrg, "QUOTE_REDEEMED", q.getLockedPrice() + " " + q.getCurrency());

            if (redis != null) {
                try { redis.delete("sd:quote:" + id); } catch (Exception ignored) { }
            }
            return Map.of("redeemed", true, "status", "REDEEMED", "quoteId", id,
                "authoritativePrice", q.getLockedPrice(), "currency", q.getCurrency());
        }

        Map<String, Object> current = verify(id, tenantOrg);
        String st = String.valueOf(current.get("status"));
        String reason = "REDEEMED".equals(st) ? "ALREADY_REDEEMED" : st;
        return Map.of("redeemed", false, "status", reason, "quoteId", id);
    }

    // F25: Sirf ACTIVE cancel hoga; REDEEMED ke liye alag refund workflow
    @Transactional
    public Map<String, Object> cancel(String quoteId, String tenantOrg) {
        String id = quoteId.trim().toUpperCase();
        int updated = quoteRepo.atomicCancel(id, tenantOrg, Instant.now());
        if (updated == 1) {
        recordEvent(id, tenantOrg, "QUOTE_CANCELLED", "cancelled while ACTIVE");

            if (redis != null) {
                try { redis.delete("sd:quote:" + id); } catch (Exception ignored) { }
            }
            return Map.of("cancelled", true, "status", "CANCELLED", "quoteId", id);
        }
        Map<String, Object> current = verify(id, tenantOrg);
        String st = String.valueOf(current.get("status"));
        String code = "REDEEMED".equals(st) ? "REFUND_WORKFLOW_REQUIRED" : st;
        return Map.of("cancelled", false, "status", code, "quoteId", id);
    }

        public List<Map<String, Object>> history(String tenantOrg, String status) {
        List<PriceLockQuote> rows = (status == null || status.isBlank())
            ? quoteRepo.findTop30ByTenantOrgOrderByCreatedAtDesc(tenantOrg)
            : quoteRepo.findTop30ByTenantOrgAndStatusOrderByCreatedAtDesc(tenantOrg, status.trim().toUpperCase());
        Instant now = Instant.now();
        return rows.stream().map(q -> {
            String effective = ("ACTIVE".equals(q.getStatus()) && !now.isBefore(q.getExpiresAt())) ? "EXPIRED" : q.getStatus();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("quoteId", q.getQuoteId());
            m.put("lockedPrice", q.getLockedPrice());
            m.put("currency", q.getCurrency());
            m.put("appliedMultiplier", q.getAppliedMultiplier());
            m.put("status", effective);
            m.put("policyVersion", q.getPolicyVersion());
            m.put("createdAt", q.getCreatedAt().toString());
            return m;
        }).toList();
    }

    public List<QuoteLifecycleEvent> events(String quoteId, String tenantOrg) {
        Map<String, Object> check = verify(quoteId, tenantOrg);
        String st = String.valueOf(check.get("status"));
        if ("NOT_FOUND".equals(st) || "FORBIDDEN".equals(st)) return List.of();
        return eventRepo.findByQuoteIdOrderByOccurredAtAsc(quoteId.trim().toUpperCase());
    }

}
