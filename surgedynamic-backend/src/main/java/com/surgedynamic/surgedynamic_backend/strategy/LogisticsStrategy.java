package com.surgedynamic.surgedynamic_backend.strategy;

import com.surgedynamic.surgedynamic_backend.model.PricingZoneRule;
import org.springframework.stereotype.Component;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class LogisticsStrategy implements PricingStrategy {
    @Override
    public String businessType() { return "LOGISTICS"; }

    @Override
    public Map<String, BigDecimal> computeSubtotal(PricingZoneRule rule, Map<String, Object> req) {
        double dist = Double.parseDouble(String.valueOf(req.getOrDefault("distanceKm", 20.0)));
        String vehicle = String.valueOf(req.getOrDefault("vehicleType", "MINI_TRUCK")).toUpperCase();
        BigDecimal capacityTons = new BigDecimal(String.valueOf(req.getOrDefault("capacityTons", "1.5")));

        BigDecimal vehicleBase = "TRUCK".equals(vehicle) ? new BigDecimal("500") : new BigDecimal("220");
        BigDecimal distFare = BigDecimal.valueOf(dist).multiply(BigDecimal.valueOf(rule.getSlab3RatePerKm()));
        BigDecimal capacityFee = capacityTons.multiply(new BigDecimal("90"));

        Map<String, BigDecimal> parts = new LinkedHashMap<>();
        parts.put("vehicleBase", vehicleBase);
        parts.put("distanceFare", distFare);
        parts.put("capacityFee", capacityFee);
        parts.put("subtotal", vehicleBase.add(distFare).add(capacityFee));
        return parts;
    }
}
