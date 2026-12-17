package com.surgedynamic.surgedynamic_backend.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "sd_org_team_members",
       uniqueConstraints = @UniqueConstraint(columnNames = {"orgId", "email"}))
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrgTeamMember {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String orgId;

    private String memberName;

    @Column(nullable = false)
    private String email;

    @Column(nullable = false)
    private String role; // OWNER, ADMIN, DEVELOPER, ANALYST

    private String status; // ACTIVE, INVITED
    private Instant createdAt;
}

