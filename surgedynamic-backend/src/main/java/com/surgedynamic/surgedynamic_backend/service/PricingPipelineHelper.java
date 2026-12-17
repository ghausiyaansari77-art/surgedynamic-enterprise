package com.surgedynamic.surgedynamic_backend.service;

import com.surgedynamic.surgedynamic_backend.model.PricingZoneRule;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class PricingPipelineHelper {

    private final Map<String, Integer> zoneVersionSeq = new ConcurrentHashMap<>();
    private final Map<String, Map<String, Object>> versionSnapshots = new ConcurrentHashMap<>();

    // F12: Har save par naya immutable version (v1.0, v1.1, ...)
    public String publishVersion(PricingZoneRule rule) {
        String code = rule.getZoneCode().toUpperCase();
        int next = zoneVersionSeq.merge(code, 1, Integer::sum);
        String ver = "v1." + (next - 1);
        String key = code + "@" + ver;
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("policyVersion", ver);
        snap.put("zoneCode", code);
        snap.put("baseFare", rule.getBaseFare());
        snap.put("maxSurgeCap", rule.getMaxSurgeCap());
        snap.put("minTripFare", rule.getMinTripFare());
        versionSnapshots.put(key, snap);
        return ver;
    }

    public String latestVersion(PricingZoneRule rule) {
        String code = rule.getZoneCode().toUpperCase();
        if (!zoneVersionSeq.containsKey(code)) {
            return publishVersion(rule);
        }
        return "v1." + (zoneVersionSeq.get(code) - 1);
    }

    public Map<String, Object> getSnapshot(String zoneCode, String version) {
        return versionSnapshots.getOrDefault(zoneCode.toUpperCase() + "@" + version, Map.of());
    }

    // F14: Peak vs Event stack nahi hoga — MAX jeetega
    public double resolveContextBoost(double peakBoost, double eventBoost, List<String> reasons) {
        if (peakBoost <= 0.0 && eventBoost <= 0.0) return 0.0;
        if (eventBoost >= peakBoost) {
            if (peakBoost > 0.0) reasons.add("PEAK_OVERRIDDEN_BY_EVENT");
            if (eventBoost > 0.0) reasons.add("EVENT_BOOST_APPLIED");
            return eventBoost;
        }
        if (eventBoost > 0.0) reasons.add("EVENT_OVERRIDDEN_BY_PEAK");
        reasons.add("PEAK_BOOST_APPLIED");
        return peakBoost;
    }

    // F15: Currency scale + BigDecimal rounding + fee + tax
    public int currencyScale(String currency) {
        return "JPY".equalsIgnoreCase(currency) ? 0 : 2;
    }

    public BigDecimal money(BigDecimal value, int scale) {
        return value.setScale(scale, RoundingMode.HALF_UP);
    }

    // F11 + F15: Audit-ready money breakdown
    public Map<String, Object> buildFinancialSummary(
            BigDecimal subtotalRaw,
            double multiplier,
            double minTripFareRaw,
            String currency,
            double taxRatePercent,
            BigDecimal platformFeeRaw,
            List<String> reasons
    ) {
        String cur = (currency == null || currency.isBlank()) ? "INR" : currency.toUpperCase();
        int scale = currencyScale(cur);

        BigDecimal subtotal = money(subtotalRaw, scale);
        BigDecimal mult = BigDecimal.valueOf(multiplier);
        BigDecimal surged = money(subtotal.multiply(mult), scale);
        BigDecimal minFare = money(BigDecimal.valueOf(minTripFareRaw), scale);

        boolean minApplied = surged.compareTo(minFare) < 0;
        BigDecimal fareAfterMin = minApplied ? minFare : surged;
        if (minApplied) reasons.add("MIN_TRIP_FARE_FLOOR");

        BigDecimal platformFee = money(platformFeeRaw, scale);
        BigDecimal taxRate = BigDecimal.valueOf(taxRatePercent).divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP);
        BigDecimal taxAmount = money(fareAfterMin.add(platformFee).multiply(taxRate), scale);
        BigDecimal grandTotal = money(fareAfterMin.add(platformFee).add(taxAmount), scale);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("currency", cur);
        out.put("subtotal", subtotal);
        out.put("surgeMultiplier", multiplier);
        out.put("surgedFare", surged);
        out.put("minFareApplied", minApplied);
        out.put("fareAfterMin", fareAfterMin);
        out.put("platformFee", platformFee);
        out.put("taxRatePercent", taxRatePercent);
        out.put("taxAmount", taxAmount);
        out.put("grandTotal", grandTotal);
        out.put("appliedReasons", reasons);
        return out;
    }
}
