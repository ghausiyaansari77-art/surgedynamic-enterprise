package com.surgedynamic.surgedynamic_backend.repository;

import com.surgedynamic.surgedynamic_backend.model.PricingRecommendation;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface PricingRecommendationRepository extends JpaRepository<PricingRecommendation, Long> {
    List<PricingRecommendation> findByZoneCodeIgnoreCaseOrderByCreatedAtDesc(String zoneCode);
    Optional<PricingRecommendation> findByRecommendationId(String recommendationId);
}
