package com.kanban.server.repository;

import com.kanban.server.model.ActivityLogEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ActivityLogRepository extends JpaRepository<ActivityLogEntity, Long> {

    @EntityGraph(attributePaths = "actor")
    Page<ActivityLogEntity> findAllByOrganizationIdOrderByCreatedAtDesc(Long organizationId, Pageable pageable);

    @EntityGraph(attributePaths = "actor")
    Page<ActivityLogEntity> findAllByProjectIdOrderByCreatedAtDesc(Long projectId, Pageable pageable);
}
