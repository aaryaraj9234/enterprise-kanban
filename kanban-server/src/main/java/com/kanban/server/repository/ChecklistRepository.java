package com.kanban.server.repository;

import com.kanban.server.model.ChecklistEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ChecklistRepository extends JpaRepository<ChecklistEntity, Long> {

    List<ChecklistEntity> findAllByTaskIdOrderBySortOrderAscIdAsc(Long taskId);
}
