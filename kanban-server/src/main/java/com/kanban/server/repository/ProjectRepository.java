package com.kanban.server.repository;

import com.kanban.server.model.ProjectEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ProjectRepository extends JpaRepository<ProjectEntity, Long> {

    boolean existsByWorkspaceIdAndProjectKeyIgnoreCase(Long workspaceId, String projectKey);

    @EntityGraph(attributePaths = "manager")
    List<ProjectEntity> findAllByWorkspaceIdOrderByNameAsc(Long workspaceId);

    @EntityGraph(attributePaths = "manager")
    List<ProjectEntity> findAllByWorkspaceIdAndArchivedFalseOrderByNameAsc(Long workspaceId);
}
