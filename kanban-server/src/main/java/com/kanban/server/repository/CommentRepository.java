package com.kanban.server.repository;

import com.kanban.server.model.CommentEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CommentRepository extends JpaRepository<CommentEntity, Long> {

    @EntityGraph(attributePaths = {"author", "parentComment"})
    List<CommentEntity> findAllByTaskIdOrderByCreatedAtAscIdAsc(Long taskId);

    @EntityGraph(attributePaths = {"author", "task", "task.project"})
    Optional<CommentEntity> findWithTaskById(Long id);
}
