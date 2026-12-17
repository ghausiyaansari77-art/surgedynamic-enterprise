package com.surgedynamic.surgedynamic_backend.quote;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/quotes")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class QuoteController {

    private final QuoteLockService quoteLockService;

    @GetMapping("/{quoteId}")
    public ResponseEntity<Map<String, Object>> verifyQuote(
            @PathVariable String quoteId,
            @RequestHeader(value = "x-tenant-org", defaultValue = "QuickRide Mobility") String tenantOrg) {
        Map<String, Object> res = quoteLockService.verify(quoteId, tenantOrg);
        String st = String.valueOf(res.get("status"));
        if ("NOT_FOUND".equals(st)) return ResponseEntity.status(404).body(res);
        if ("FORBIDDEN".equals(st)) return ResponseEntity.status(403).body(res);
        return ResponseEntity.ok(res);
    }

        @GetMapping
    public java.util.List<Map<String, Object>> listQuotes(
            @RequestHeader(value = "x-tenant-org", defaultValue = "QuickRide Mobility") String tenantOrg,
            @RequestParam(required = false) String status) {
        return quoteLockService.history(tenantOrg, status);
    }

    @GetMapping("/{quoteId}/events")
    public java.util.List<?> quoteEvents(
            @PathVariable String quoteId,
            @RequestHeader(value = "x-tenant-org", defaultValue = "QuickRide Mobility") String tenantOrg) {
        return quoteLockService.events(quoteId, tenantOrg);
    }


    @PostMapping("/{quoteId}/redeem")
    public ResponseEntity<Map<String, Object>> redeemQuote(
            @PathVariable String quoteId,
            @RequestHeader(value = "x-tenant-org", defaultValue = "QuickRide Mobility") String tenantOrg,
            @RequestBody(required = false) Map<String, Object> body) {
        String customerRef = body != null && body.get("customerRef") != null ? String.valueOf(body.get("customerRef")) : "";
        String tripFp = body != null && body.get("tripFingerprint") != null ? String.valueOf(body.get("tripFingerprint")) : "";
        Map<String, Object> res = quoteLockService.redeem(quoteId, tenantOrg, customerRef, tripFp);
        if (Boolean.TRUE.equals(res.get("redeemed"))) return ResponseEntity.ok(res);
        String st = String.valueOf(res.get("status"));
        if ("FORBIDDEN".equals(st) || "QUOTE_BINDING_MISMATCH".equals(st) || "QUOTE_TAMPERED".equals(st)) {
            return ResponseEntity.status(403).body(res);
        }
        if ("NOT_FOUND".equals(st)) return ResponseEntity.status(404).body(res);
        if ("EXPIRED".equals(st)) return ResponseEntity.status(410).body(res);
        return ResponseEntity.status(409).body(res);
    }

    @PostMapping("/{quoteId}/cancel")
    public ResponseEntity<Map<String, Object>> cancelQuote(
            @PathVariable String quoteId,
            @RequestHeader(value = "x-tenant-org", defaultValue = "QuickRide Mobility") String tenantOrg) {
        Map<String, Object> res = quoteLockService.cancel(quoteId, tenantOrg);
        if (Boolean.TRUE.equals(res.get("cancelled"))) return ResponseEntity.ok(res);
        String st = String.valueOf(res.get("status"));
        if ("FORBIDDEN".equals(st)) return ResponseEntity.status(403).body(res);
        if ("NOT_FOUND".equals(st)) return ResponseEntity.status(404).body(res);
        if ("EXPIRED".equals(st)) return ResponseEntity.status(410).body(res);
        return ResponseEntity.status(409).body(res);
    }
}
