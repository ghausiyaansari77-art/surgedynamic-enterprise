package com.surgedynamic.surgedynamic_backend.repository;

import com.surgedynamic.surgedynamic_backend.model.TamperEvidentAuditRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface TamperEvidentAuditRepository extends JpaRepository<TamperEvidentAuditRecord, Long> {
    List<TamperEvidentAuditRecord> findAllByOrderByIdAsc();
    Optional<TamperEvidentAuditRecord> findTopByOrderByIdDesc();
}
