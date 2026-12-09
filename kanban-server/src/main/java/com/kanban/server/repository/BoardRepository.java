package com.kanban.server.repository;

import com.kanban.server.model.BoardEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface BoardRepository extends JpaRepository<BoardEntity, Long> {

    @EntityGraph(attributePaths = "workflow")
    List<BoardEntity> findAllByProjectIdOrderByNameAsc(Long projectId);

    @EntityGraph(attributePaths = "workflow")
    List<BoardEntity> findAllByProjectIdAndArchivedFalseOrderByNameAsc(Long projectId);
}
