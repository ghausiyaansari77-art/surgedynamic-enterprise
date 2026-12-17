package com.surgedynamic.surgedynamic_backend.developer;

import com.surgedynamic.surgedynamic_backend.model.WebhookDeliveryLog;
import com.surgedynamic.surgedynamic_backend.service.SurgePricingEngineService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class DeveloperPlatformController {

    private final DeveloperPlatformService devService;
    private final SurgePricingEngineService pricingService;

    // F111: OpenAPI 3.1.0 Specification JSON
    @GetMapping("/api/v1/developer/openapi.json")
    public Map<String, Object> openApiSpec() {
        return devService.getOpenApi31Spec();
    }

    // F114-F120: Developer Portal Bundle (Status, Changelog, SDKs, Webhooks)
    @GetMapping("/api/v1/developer/portal")
    public Map<String, Object> developerPortal() {
        return devService.getDeveloperPortalBundle();
    }

    // F116: Dispatch Outbound Webhook Event
    @PostMapping("/api/v1/developer/webhooks/dispatch")
    public WebhookDeliveryLog dispatchWebhook(@RequestBody Map<String, Object> req) {
        return devService.dispatchWebhook(
            String.valueOf(req.getOrDefault("tenantOrg", "QuickRide Mobility")),
            String.valueOf(req.getOrDefault("targetUrl", "https://quickride.io")),
            String.valueOf(req.getOrDefault("eventType", "quote.created")),
            req.get("payloadJson") != null ? String.valueOf(req.get("payloadJson")) : null,
            Boolean.parseBoolean(String.valueOf(req.getOrDefault("simulateFailure", false)))
        );
    }

    // F117: Retry Failed Webhook Delivery
    @PostMapping("/api/v1/developer/webhooks/{deliveryId}/retry")
    public WebhookDeliveryLog retryWebhook(@PathVariable String deliveryId) {
        return devService.retryWebhook(deliveryId);
    }

    // F118 & F113: API Versioning V2 + Sandbox Environment Isolation
    @PostMapping("/api/v2/surge/quote")
    public ResponseEntity<Map<String, Object>> calculateQuoteV2(
            @RequestHeader(value = "X-API-Key", required = false) String apiKey,
            @RequestHeader(value = "X-Environment", defaultValue = "PRODUCTION") String environment,
            @RequestBody Map<String, Object> req) {

        boolean isSandbox = "SANDBOX".equalsIgnoreCase(environment);
        Map<String, Object> v1Result = pricingService.calculateQuote(req, apiKey);

        Map<String, Object> v2Envelope = new LinkedHashMap<>();
        v2Envelope.put("apiVersion", "v2");
        v2Envelope.put("environment", isSandbox ? "SANDBOX" : "PRODUCTION");
        v2Envelope.put("sandboxIsolated", isSandbox);
        v2Envelope.put("quoteId", isSandbox ? "SBX-" + v1Result.get("quoteId") : v1Result.get("quoteId"));
        v2Envelope.put("surgeMultiplier", v1Result.get("surgeMultiplier"));
        v2Envelope.put("finalPrice", v1Result.get("finalPrice"));
        v2Envelope.put("data", v1Result);

        return ResponseEntity.ok()
            .header("X-API-Version", "v2")
            .header("X-Environment", isSandbox ? "SANDBOX" : "PRODUCTION")
            .body(v2Envelope);
    }
}
