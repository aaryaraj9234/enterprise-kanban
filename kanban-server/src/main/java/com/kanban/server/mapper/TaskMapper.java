package com.kanban.server.mapper;

import com.kanban.common.dto.ChecklistDto;
import com.kanban.common.dto.ChecklistItemDto;
import com.kanban.common.dto.LabelDto;
import com.kanban.common.dto.SubtaskDto;
import com.kanban.common.dto.TaskDependencyDto;
import com.kanban.common.dto.TaskDto;
import com.kanban.server.model.ChecklistEntity;
import com.kanban.server.model.ChecklistItemEntity;
import com.kanban.server.model.LabelEntity;
import com.kanban.server.model.SubtaskEntity;
import com.kanban.server.model.TaskDependencyEntity;
import com.kanban.server.model.TaskEntity;
import com.kanban.server.model.UserEntity;

import java.util.List;

/**
 * Maps task, subtask, checklist, and label entities to shared DTOs.
 */
public final class TaskMapper {

    private TaskMapper() {
    }

    public static LabelDto toLabelDto(LabelEntity entity) {
        return new LabelDto(
                entity.getId(),
                entity.getProject().getId(),
                entity.getName(),
                entity.getColorHex()
        );
    }

    public static SubtaskDto toSubtaskDto(SubtaskEntity entity) {
        UserEntity assignee = entity.getAssignee();
        return new SubtaskDto(
                entity.getId(),
                entity.getTask().getId(),
                entity.getTitle(),
                assignee != null ? assignee.getId() : null,
                assignee != null ? assignee.getUsername() : null,
                entity.getDueDate(),
                entity.isCompleted(),
                entity.getSortOrder(),
                entity.getVersion()
        );
    }

    public static ChecklistItemDto toChecklistItemDto(ChecklistItemEntity entity) {
        return new ChecklistItemDto(
                entity.getId(),
                entity.getChecklist().getId(),
                entity.getContent(),
                entity.isCompleted(),
                entity.getSortOrder()
        );
    }

    public static ChecklistDto toChecklistDto(ChecklistEntity entity, List<ChecklistItemEntity> items) {
        return new ChecklistDto(
                entity.getId(),
                entity.getTask().getId(),
                entity.getTitle(),
                entity.getSortOrder(),
                items.stream().map(TaskMapper::toChecklistItemDto).toList()
        );
    }

    public static TaskDependencyDto toDependencyDto(TaskDependencyEntity dep, boolean currentlyBlocking) {
        TaskEntity pred = dep.getPredecessorTask();
        TaskEntity succ = dep.getSuccessorTask();
        UserEntity approver = dep.getOverrideApprovedBy();
        boolean predTerminal = pred.getStatus().isTerminal()
                || pred.getStatus().getCategory() == com.kanban.common.enums.WorkflowStatusCategory.DONE;
        return new TaskDependencyDto(
                dep.getId(),
                pred.getId(),
                pred.getTaskKey(),
                pred.getTitle(),
                predTerminal,
                succ.getId(),
                succ.getTaskKey(),
                succ.getTitle(),
                dep.getDependencyType(),
                currentlyBlocking,
                approver != null ? approver.getId() : null,
                approver != null ? approver.getUsername() : null,
                dep.getOverrideReason(),
                dep.getCreatedAt()
        );
    }

    public static TaskDto toTaskDto(
            TaskEntity entity,
            int subtaskCount,
            int completedSubtaskCount,
            int checklistItemCount,
            int completedChecklistItemCount,
            boolean blocked
    ) {
        int totalUnits = subtaskCount + checklistItemCount;
        int completedUnits = completedSubtaskCount + completedChecklistItemCount;
        int completionPercent = totalUnits == 0 ? 0 : (int) Math.round((completedUnits * 100.0) / totalUnits);

        return new TaskDto(
                entity.getId(),
                entity.getTaskKey(),
                entity.getProject().getId(),
                entity.getBoard().getId(),
                entity.getColumn().getId(),
                entity.getStatus().getId(),
                entity.getStatus().getCode(),
                entity.getStatus().getName(),
                entity.getParentTask() != null ? entity.getParentTask().getId() : null,
                entity.getTitle(),
                entity.getDescription(),
                entity.getTaskType(),
                entity.getPriority(),
                entity.getStartDate(),
                entity.getDueDate(),
                entity.getEstimatedHours(),
                entity.getActualHours(),
                entity.getPositionIndex(),
                entity.getRecurrenceCron(),
                entity.getCustomFieldsJson(),
                entity.isArchived(),
                entity.getCreatedBy().getId(),
                entity.getUpdatedBy().getId(),
                entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getAssignees().stream().map(UserEntity::getId).sorted().toList(),
                entity.getWatchers().stream().map(UserEntity::getId).sorted().toList(),
                entity.getLabels().stream().map(TaskMapper::toLabelDto).toList(),
                subtaskCount,
                completedSubtaskCount,
                checklistItemCount,
                completedChecklistItemCount,
                completionPercent,
                blocked
        );
    }
}
