package com.surgedynamic.surgedynamic_backend.strategy;

import com.surgedynamic.surgedynamic_backend.model.PricingZoneRule;
import org.springframework.stereotype.Component;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class BikeTaxiStrategy implements PricingStrategy {
    @Override
    public String businessType() { return "BIKE_TAXI"; }

    @Override
    public Map<String, BigDecimal> computeSubtotal(PricingZoneRule rule, Map<String, Object> req) {
        double dist = Double.parseDouble(String.valueOf(req.getOrDefault("distanceKm", 12.5)));
        double dur = Double.parseDouble(String.valueOf(req.getOrDefault("durationMin", 28.0)));
        int wait = Integer.parseInt(String.valueOf(req.getOrDefault("waitingMinutes", 0)));

        BigDecimal base = BigDecimal.valueOf(rule.getBaseFare());
        double d1 = Math.min(dist, 5.0) * rule.getSlab1RatePerKm();
        double d2 = (dist > 5.0 ? Math.min(dist - 5.0, 10.0) : 0.0) * rule.getSlab2RatePerKm();
        double d3 = (dist > 15.0 ? dist - 15.0 : 0.0) * rule.getSlab3RatePerKm();
        BigDecimal distFare = BigDecimal.valueOf(d1 + d2 + d3);
        BigDecimal durFare = BigDecimal.valueOf(dur).multiply(BigDecimal.valueOf(rule.getPerMinuteRate()));
        int billWait = Math.max(0, wait - rule.getFreeWaitingMins());
        BigDecimal waitFare = BigDecimal.valueOf(billWait).multiply(BigDecimal.valueOf(rule.getWaitingRatePerMin()));

        Map<String, BigDecimal> parts = new LinkedHashMap<>();
        parts.put("baseFare", base);
        parts.put("distanceFare", distFare);
        parts.put("durationFare", durFare);
        parts.put("waitingFare", waitFare);
        parts.put("subtotal", base.add(distFare).add(durFare).add(waitFare));
        return parts;
    }
}
