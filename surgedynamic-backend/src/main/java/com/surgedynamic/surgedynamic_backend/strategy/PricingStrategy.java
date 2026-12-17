package com.surgedynamic.surgedynamic_backend.strategy;

import com.surgedynamic.surgedynamic_backend.model.PricingZoneRule;
import java.math.BigDecimal;
import java.util.Map;

public interface PricingStrategy {
    String businessType();
    Map<String, BigDecimal> computeSubtotal(PricingZoneRule rule, Map<String, Object> req);
}
