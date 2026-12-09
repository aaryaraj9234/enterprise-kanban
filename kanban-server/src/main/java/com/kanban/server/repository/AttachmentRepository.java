package com.kanban.server.repository;

import com.kanban.server.model.AttachmentEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AttachmentRepository extends JpaRepository<AttachmentEntity, Long> {

    @EntityGraph(attributePaths = "uploadedBy")
    List<AttachmentEntity> findAllByTaskIdOrderByCreatedAtDescIdDesc(Long taskId);

    @EntityGraph(attributePaths = {"uploadedBy", "task", "task.project"})
    Optional<AttachmentEntity> findWithTaskById(Long id);
}
