package com.surgedynamic.surgedynamic_backend.quote;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import com.surgedynamic.surgedynamic_backend.model.IdempotencyRecord;
import com.surgedynamic.surgedynamic_backend.repository.IdempotencyRecordRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.function.Supplier;

@Service
@RequiredArgsConstructor
public class IdempotencyService {

    private final IdempotencyRecordRepository repo;
    private final ObjectMapper mapper = new ObjectMapper();

    @Autowired(required = false)
    private StringRedisTemplate redis;

    private String canonicalHash(Map<String, Object> body) {
        try {
            TreeMap<String, Object> sorted = new TreeMap<>(body != null ? body : Map.of());
            String json = mapper.writeValueAsString(sorted);
            byte[] dig = MessageDigest.getInstance("SHA-256").digest(json.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(dig);
        } catch (Exception e) {
            throw new IllegalStateException("Hash error", e);
        }
    }

    public Map<String, Object> executeIdempotent(
            String tenantOrg, String idempotencyKey,
            Map<String, Object> requestBody,
            Supplier<Map<String, Object>> action
    ) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return action.get();
        }
        String tenant = (tenantOrg == null || tenantOrg.isBlank()) ? "QuickRide Mobility" : tenantOrg.trim();
        String key = idempotencyKey.trim();
        String reqHash = canonicalHash(requestBody);
        String redisKey = "sd:idem:" + tenant + ":" + key;

        // 1) Fast Redis check
        if (redis != null) {
            try {
                String cached = redis.opsForValue().get(redisKey);
                if (cached != null && cached.contains("|")) {
                    int idx = cached.indexOf('|');
                    String savedHash = cached.substring(0, idx);
                    if (!savedHash.equals(reqHash)) {
                        return Map.of("conflict", true, "status", "IDEMPOTENCY_PAYLOAD_MISMATCH", "idempotencyKey", key);
                    }
                    Map<String, Object> replay = mapper.readValue(cached.substring(idx + 1), new TypeReference<>() {});
                    replay.put("idempotentReplay", true);
                    return replay;
                }
            } catch (Exception ignored) { }
        }

        // 2) Authoritative DB check
        Optional<IdempotencyRecord> existing = repo.findByTenantOrgAndIdempotencyKey(tenant, key);
        if (existing.isPresent() && Instant.now().isBefore(existing.get().getExpiresAt())) {
            IdempotencyRecord rec = existing.get();
            if (!rec.getRequestHash().equals(reqHash)) {
                return Map.of("conflict", true, "status", "IDEMPOTENCY_PAYLOAD_MISMATCH", "idempotencyKey", key);
            }
            try {
                Map<String, Object> replay = mapper.readValue(rec.getResponseJson(), new TypeReference<>() {});
                replay.put("idempotentReplay", true);
                return replay;
            } catch (Exception e) {
                throw new IllegalStateException("Corrupt idempotency payload", e);
            }
        }

        // 3) First execution
        Map<String, Object> fresh = new LinkedHashMap<>(action.get());
        fresh.put("idempotentReplay", false);
        try {
            String respJson = mapper.writeValueAsString(fresh);
            repo.save(IdempotencyRecord.builder()
                .tenantOrg(tenant).idempotencyKey(key).requestHash(reqHash)
                .responseJson(respJson).createdAt(Instant.now())
                .expiresAt(Instant.now().plus(Duration.ofHours(24))).build());
            if (redis != null) {
                try { redis.opsForValue().set(redisKey, reqHash + "|" + respJson, Duration.ofHours(24)); } catch (Exception ignored) { }
            }
        } catch (DataIntegrityViolationException race) {
            // Concurrent identical retry won the unique constraint -> replay safely
            return executeIdempotent(tenant, key, requestBody, action);
        } catch (Exception ignored) { }

        return fresh;
    }
}
