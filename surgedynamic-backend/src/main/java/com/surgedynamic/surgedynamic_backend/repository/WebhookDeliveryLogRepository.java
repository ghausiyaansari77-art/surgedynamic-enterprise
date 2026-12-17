package com.surgedynamic.surgedynamic_backend.repository;

import com.surgedynamic.surgedynamic_backend.model.WebhookDeliveryLog;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface WebhookDeliveryLogRepository extends JpaRepository<WebhookDeliveryLog, Long> {
    List<WebhookDeliveryLog> findTop20ByOrderByLastAttemptAtDesc();
    Optional<WebhookDeliveryLog> findByDeliveryId(String deliveryId);
}
