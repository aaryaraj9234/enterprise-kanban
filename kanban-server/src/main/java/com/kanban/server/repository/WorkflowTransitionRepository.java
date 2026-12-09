package com.kanban.server.repository;

import com.kanban.server.model.WorkflowTransitionEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WorkflowTransitionRepository extends JpaRepository<WorkflowTransitionEntity, Long> {

    @EntityGraph(attributePaths = {"fromStatus", "toStatus"})
    List<WorkflowTransitionEntity> findAllByWorkflowIdOrderByIdAsc(Long workflowId);

    Optional<WorkflowTransitionEntity> findByWorkflowIdAndFromStatusIdAndToStatusId(
            Long workflowId,
            Long fromStatusId,
            Long toStatusId
    );
}
