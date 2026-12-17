package com.surgedynamic.surgedynamic_backend.repository;

import com.surgedynamic.surgedynamic_backend.model.SecurityAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface SecurityAuditLogRepository extends JpaRepository<SecurityAuditLog, Long> {
    List<SecurityAuditLog> findTop25ByOrderByCreatedAtDesc();
    long countByOutcome(String outcome);
}
