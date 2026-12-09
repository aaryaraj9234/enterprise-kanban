package com.kanban.server.repository;

import com.kanban.server.model.BoardColumnEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BoardColumnRepository extends JpaRepository<BoardColumnEntity, Long> {

    @Override
    @EntityGraph(attributePaths = "status")
    Optional<BoardColumnEntity> findById(Long id);

    @EntityGraph(attributePaths = "status")
    List<BoardColumnEntity> findAllByBoardIdOrderBySortOrderAsc(Long boardId);

    long countByStatusId(Long statusId);
}
