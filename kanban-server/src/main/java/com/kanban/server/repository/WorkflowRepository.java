package com.kanban.server.repository;

import com.kanban.server.model.WorkflowEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface WorkflowRepository extends JpaRepository<WorkflowEntity, Long> {

    List<WorkflowEntity> findAllByProjectIdOrderByNameAsc(Long projectId);

    List<WorkflowEntity> findAllByProjectIsNullAndTemplateTrueOrderByNameAsc();
}
