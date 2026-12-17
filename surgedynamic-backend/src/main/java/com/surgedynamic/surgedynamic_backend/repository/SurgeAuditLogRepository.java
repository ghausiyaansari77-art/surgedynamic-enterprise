package com.surgedynamic.surgedynamic_backend.repository;

import com.surgedynamic.surgedynamic_backend.model.SurgeAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface SurgeAuditLogRepository extends JpaRepository<SurgeAuditLog, Long> {
    List<SurgeAuditLog> findTop20ByOrderByCreatedAtDesc();
}

