package com.surgedynamic.surgedynamic_backend.repository;

import com.surgedynamic.surgedynamic_backend.model.HistoricalDemandRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface HistoricalDemandRecordRepository extends JpaRepository<HistoricalDemandRecord, Long> {
    List<HistoricalDemandRecord> findByZoneCodeIgnoreCaseOrderByRecordedAtDesc(String zoneCode);
}

