package com.surgedynamic.surgedynamic_backend.strategy;

import com.surgedynamic.surgedynamic_backend.model.PricingZoneRule;
import org.springframework.stereotype.Component;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class FoodDeliveryStrategy implements PricingStrategy {
    @Override
    public String businessType() { return "FOOD_DELIVERY"; }

    @Override
    public Map<String, BigDecimal> computeSubtotal(PricingZoneRule rule, Map<String, Object> req) {
        double dist = Double.parseDouble(String.valueOf(req.getOrDefault("distanceKm", 5.0)));
        BigDecimal deliveryFee = new BigDecimal(String.valueOf(req.getOrDefault("deliveryFee", "25")));
        BigDecimal distFare = BigDecimal.valueOf(dist).multiply(BigDecimal.valueOf(rule.getSlab1RatePerKm()));

        Map<String, BigDecimal> parts = new LinkedHashMap<>();
        parts.put("deliveryFee", deliveryFee);
        parts.put("distanceFare", distFare);
        parts.put("subtotal", deliveryFee.add(distFare));
        return parts;
    }
}
