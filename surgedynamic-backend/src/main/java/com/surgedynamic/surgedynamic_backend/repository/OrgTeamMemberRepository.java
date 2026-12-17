package com.surgedynamic.surgedynamic_backend.repository;

import com.surgedynamic.surgedynamic_backend.model.OrgTeamMember;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface OrgTeamMemberRepository extends JpaRepository<OrgTeamMember, Long> {
    List<OrgTeamMember> findByOrgIdIgnoreCaseOrderByIdAsc(String orgId);
    Optional<OrgTeamMember> findByOrgIdIgnoreCaseAndEmailIgnoreCase(String orgId, String email);
}
