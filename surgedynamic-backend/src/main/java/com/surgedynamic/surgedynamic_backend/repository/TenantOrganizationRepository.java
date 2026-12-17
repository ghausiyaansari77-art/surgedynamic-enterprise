package com.surgedynamic.surgedynamic_backend.repository;

import com.surgedynamic.surgedynamic_backend.model.TenantOrganization;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface TenantOrganizationRepository extends JpaRepository<TenantOrganization, Long> {
    Optional<TenantOrganization> findByOrgIdIgnoreCase(String orgId);
    Optional<TenantOrganization> findByCompanyNameIgnoreCase(String companyName);
}
