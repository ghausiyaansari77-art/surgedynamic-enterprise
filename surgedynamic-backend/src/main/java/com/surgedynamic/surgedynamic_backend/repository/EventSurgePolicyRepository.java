package com.surgedynamic.surgedynamic_backend.repository;

import com.surgedynamic.surgedynamic_backend.model.EventSurgePolicy;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface EventSurgePolicyRepository extends JpaRepository<EventSurgePolicy, Long> {
    List<EventSurgePolicy> findByZoneCodeIgnoreCaseAndActiveTrue(String zoneCode);
}
