package com.kanban.server.repository;

import com.kanban.server.model.InvitationEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface InvitationRepository extends JpaRepository<InvitationEntity, Long> {

    @EntityGraph(attributePaths = {"organization", "workspace", "project", "invitedBy"})
    Optional<InvitationEntity> findByTokenHash(String tokenHash);

    List<InvitationEntity> findAllByOrganizationIdOrderByCreatedAtDesc(Long organizationId);
}
