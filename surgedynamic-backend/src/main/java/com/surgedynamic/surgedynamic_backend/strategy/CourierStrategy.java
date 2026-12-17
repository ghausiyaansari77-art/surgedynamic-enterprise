package com.surgedynamic.surgedynamic_backend.strategy;

import com.surgedynamic.surgedynamic_backend.model.PricingZoneRule;
import org.springframework.stereotype.Component;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class CourierStrategy implements PricingStrategy {
    @Override
    public String businessType() { return "COURIER"; }

    @Override
    public Map<String, BigDecimal> computeSubtotal(PricingZoneRule rule, Map<String, Object> req) {
        double dist = Double.parseDouble(String.valueOf(req.getOrDefault("distanceKm", 8.0)));
        BigDecimal weightKg = new BigDecimal(String.valueOf(req.getOrDefault("weightKg", "2.5")));
        String urgency = String.valueOf(req.getOrDefault("urgency", "STANDARD")).toUpperCase();

        BigDecimal distFare = BigDecimal.valueOf(dist).multiply(BigDecimal.valueOf(rule.getSlab2RatePerKm()));
        BigDecimal weightFee = weightKg.multiply(new BigDecimal("12"));
        BigDecimal urgencyFee = "EXPRESS".equals(urgency) ? new BigDecimal("60") : BigDecimal.ZERO;

        Map<String, BigDecimal> parts = new LinkedHashMap<>();
        parts.put("distanceFare", distFare);
        parts.put("weightFee", weightFee);
        parts.put("urgencyFee", urgencyFee);
        parts.put("subtotal", distFare.add(weightFee).add(urgencyFee));
        return parts;
    }
}
