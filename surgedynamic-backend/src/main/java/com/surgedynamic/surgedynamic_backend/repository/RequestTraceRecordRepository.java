package com.surgedynamic.surgedynamic_backend.repository;

import com.surgedynamic.surgedynamic_backend.model.RequestTraceRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface RequestTraceRecordRepository extends JpaRepository<RequestTraceRecord, Long> {
    List<RequestTraceRecord> findTop30ByOrderByRecordedAtDesc();
    long countByStatus(String status);
}
