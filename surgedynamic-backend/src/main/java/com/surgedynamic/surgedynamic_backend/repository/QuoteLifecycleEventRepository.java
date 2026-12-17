package com.surgedynamic.surgedynamic_backend.repository;

import com.surgedynamic.surgedynamic_backend.model.QuoteLifecycleEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface QuoteLifecycleEventRepository extends JpaRepository<QuoteLifecycleEvent, Long> {
    List<QuoteLifecycleEvent> findByQuoteIdOrderByOccurredAtAsc(String quoteId);
    boolean existsByQuoteIdAndEventType(String quoteId, String eventType);
}

