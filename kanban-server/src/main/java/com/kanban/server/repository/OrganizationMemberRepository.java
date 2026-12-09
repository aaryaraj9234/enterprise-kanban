package com.kanban.server.repository;

import com.kanban.server.model.OrganizationMemberEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface OrganizationMemberRepository extends JpaRepository<OrganizationMemberEntity, Long> {

    Optional<OrganizationMemberEntity> findByOrganizationIdAndUserId(Long organizationId, Long userId);

    @EntityGraph(attributePaths = "user")
    List<OrganizationMemberEntity> findAllByOrganizationIdOrderByJoinedAtAsc(Long organizationId);

    void deleteByOrganizationIdAndUserId(Long organizationId, Long userId);
}
