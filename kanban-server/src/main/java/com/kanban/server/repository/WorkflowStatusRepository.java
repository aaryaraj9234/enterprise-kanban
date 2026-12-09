package com.kanban.server.repository;

import com.kanban.server.model.WorkflowStatusEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WorkflowStatusRepository extends JpaRepository<WorkflowStatusEntity, Long> {

    boolean existsByWorkflowIdAndCodeIgnoreCase(Long workflowId, String code);

    Optional<WorkflowStatusEntity> findByWorkflowIdAndCodeIgnoreCase(Long workflowId, String code);

    List<WorkflowStatusEntity> findAllByWorkflowIdOrderBySortOrderAscIdAsc(Long workflowId);
}
