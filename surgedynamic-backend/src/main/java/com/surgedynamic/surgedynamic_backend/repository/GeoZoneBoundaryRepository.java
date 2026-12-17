package com.surgedynamic.surgedynamic_backend.repository;

import com.surgedynamic.surgedynamic_backend.model.GeoZoneBoundary;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface GeoZoneBoundaryRepository extends JpaRepository<GeoZoneBoundary, Long> {
    List<GeoZoneBoundary> findByCityCodeIgnoreCase(String cityCode);
    Optional<GeoZoneBoundary> findByZoneCodeIgnoreCase(String zoneCode);
}

