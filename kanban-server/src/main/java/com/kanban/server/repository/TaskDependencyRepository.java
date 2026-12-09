package com.kanban.server.repository;

import com.kanban.common.enums.DependencyType;
import com.kanban.server.model.TaskDependencyEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TaskDependencyRepository extends JpaRepository<TaskDependencyEntity, Long> {

    boolean existsByPredecessorTaskIdAndSuccessorTaskIdAndDependencyType(
            Long predecessorTaskId,
            Long successorTaskId,
            DependencyType dependencyType
    );

    @EntityGraph(attributePaths = {"predecessorTask", "predecessorTask.status", "successorTask", "overrideApprovedBy"})
    Optional<TaskDependencyEntity> findWithTasksById(Long id);

    @EntityGraph(attributePaths = {"predecessorTask", "predecessorTask.status", "successorTask", "overrideApprovedBy"})
    List<TaskDependencyEntity> findAllBySuccessorTaskId(Long successorTaskId);

    @EntityGraph(attributePaths = {"predecessorTask", "predecessorTask.status", "successorTask", "successorTask.status", "overrideApprovedBy"})
    List<TaskDependencyEntity> findAllByPredecessorTaskId(Long predecessorTaskId);

    @Query("SELECT d FROM TaskDependencyEntity d " +
            "JOIN FETCH d.predecessorTask p " +
            "JOIN FETCH p.status " +
            "JOIN FETCH d.successorTask s " +
            "LEFT JOIN FETCH d.overrideApprovedBy " +
            "WHERE p.project.id = :projectId")
    List<TaskDependencyEntity> findAllByProjectId(@Param("projectId") Long projectId);
}
