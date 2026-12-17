package com.surgedynamic.surgedynamic_backend.repository;

import com.surgedynamic.surgedynamic_backend.model.PricingZoneRule;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface PricingZoneRuleRepository extends JpaRepository<PricingZoneRule, Long> {
    Optional<PricingZoneRule> findByZoneCodeIgnoreCase(String zoneCode);
}
