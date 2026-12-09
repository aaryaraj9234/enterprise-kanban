package com.kanban.server.repository;

import com.kanban.server.model.WorkspaceEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface WorkspaceRepository extends JpaRepository<WorkspaceEntity, Long> {

    boolean existsByOrganizationIdAndNameIgnoreCase(Long organizationId, String name);

    List<WorkspaceEntity> findAllByOrganizationIdOrderByNameAsc(Long organizationId);

    List<WorkspaceEntity> findAllByOrganizationIdAndArchivedFalseOrderByNameAsc(Long organizationId);
}
