package com.surgedynamic.surgedynamic_backend.repository;

import com.surgedynamic.surgedynamic_backend.model.SaasApiCredential;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface SaasApiCredentialRepository extends JpaRepository<SaasApiCredential, Long> {
    Optional<SaasApiCredential> findByKeyHash(String keyHash);
    Optional<SaasApiCredential> findByKeyIdAndOrgIdIgnoreCase(String keyId, String orgId);
    List<SaasApiCredential> findByOrgIdIgnoreCaseOrderByCreatedAtDesc(String orgId);
}

