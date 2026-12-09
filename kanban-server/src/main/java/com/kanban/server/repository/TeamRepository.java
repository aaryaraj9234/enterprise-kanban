package com.kanban.server.repository;

import com.kanban.server.model.TeamEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TeamRepository extends JpaRepository<TeamEntity, Long> {

    boolean existsByOrganizationIdAndNameIgnoreCase(Long organizationId, String name);

    List<TeamEntity> findAllByOrganizationIdOrderByNameAsc(Long organizationId);
}
