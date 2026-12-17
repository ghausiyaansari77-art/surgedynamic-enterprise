package com.surgedynamic.surgedynamic_backend.repository;

import com.surgedynamic.surgedynamic_backend.model.OutboxEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {
    List<OutboxEvent> findTop15ByOrderByCreatedAtDesc();
    long countByStatus(String status);
}

