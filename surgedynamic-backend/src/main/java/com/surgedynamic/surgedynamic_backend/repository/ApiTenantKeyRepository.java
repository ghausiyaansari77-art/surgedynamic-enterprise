package com.surgedynamic.surgedynamic_backend.repository;

import com.surgedynamic.surgedynamic_backend.model.ApiTenantKey;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface ApiTenantKeyRepository extends JpaRepository<ApiTenantKey, Long> {
    Optional<ApiTenantKey> findByApiKey(String apiKey);
}
