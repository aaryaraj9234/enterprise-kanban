package com.kanban.server.repository;

import com.kanban.server.model.ChecklistItemEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ChecklistItemRepository extends JpaRepository<ChecklistItemEntity, Long> {

    List<ChecklistItemEntity> findAllByChecklistIdOrderBySortOrderAscIdAsc(Long checklistId);

    @Query("SELECT COUNT(i) FROM ChecklistItemEntity i WHERE i.checklist.task.id = :taskId")
    int countTotalByTaskId(@Param("taskId") Long taskId);

    @Query("SELECT COUNT(i) FROM ChecklistItemEntity i WHERE i.checklist.task.id = :taskId AND i.completed = true")
    int countCompletedByTaskId(@Param("taskId") Long taskId);
}
