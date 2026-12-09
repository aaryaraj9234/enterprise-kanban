package com.kanban.server.repository;

import com.kanban.server.model.SubtaskEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SubtaskRepository extends JpaRepository<SubtaskEntity, Long> {

    @EntityGraph(attributePaths = "assignee")
    List<SubtaskEntity> findAllByTaskIdOrderBySortOrderAscIdAsc(Long taskId);

    int countByTaskId(Long taskId);

    int countByTaskIdAndCompletedTrue(Long taskId);
}
