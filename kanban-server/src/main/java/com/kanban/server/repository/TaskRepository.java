package com.kanban.server.repository;

import com.kanban.server.model.TaskEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface TaskRepository extends JpaRepository<TaskEntity, Long>, JpaSpecificationExecutor<TaskEntity> {

    boolean existsByTaskKey(String taskKey);

    long countByProjectId(Long projectId);

    long countByColumnIdAndArchivedFalse(Long columnId);

    @Query("SELECT t.column.id, COUNT(t) FROM TaskEntity t " +
            "WHERE t.board.id = :boardId AND t.archived = false GROUP BY t.column.id")
    List<Object[]> countActiveByBoardGroupedByColumn(@Param("boardId") Long boardId);

    @Override
    @EntityGraph(attributePaths = {"status", "column", "board", "project", "assignees", "watchers", "labels"})
    Optional<TaskEntity> findById(Long id);

    @EntityGraph(attributePaths = {"status", "column", "assignees", "watchers", "labels"})
    List<TaskEntity> findAllByBoardIdAndArchivedFalseOrderByColumnIdAscPositionIndexAscIdAsc(Long boardId);

    @EntityGraph(attributePaths = {"status", "column", "assignees", "watchers", "labels"})
    List<TaskEntity> findAllByBoardIdOrderByColumnIdAscPositionIndexAscIdAsc(Long boardId);

    @EntityGraph(attributePaths = {"status", "column", "assignees", "watchers", "labels"})
    List<TaskEntity> findAllByColumnIdAndArchivedFalseOrderByPositionIndexAscIdAsc(Long columnId);

    @EntityGraph(attributePaths = {"status", "assignees"})
    List<TaskEntity> findAllByProjectIdAndArchivedFalseOrderByIdAsc(Long projectId);

    @EntityGraph(attributePaths = {"status", "assignees", "watchers"})
    List<TaskEntity> findAllByArchivedFalseAndDueDateIsNotNullAndDueDateLessThanEqual(LocalDate ceiling);

    @EntityGraph(attributePaths = {"status", "column", "board", "project", "createdBy", "assignees", "watchers", "labels"})
    List<TaskEntity> findAllByArchivedFalseAndRecurrenceCronIsNotNull();
}
