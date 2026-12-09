package com.kanban.server.mapper;

import com.kanban.common.dto.BoardColumnDto;
import com.kanban.common.dto.BoardDto;
import com.kanban.common.dto.WorkflowDto;
import com.kanban.common.dto.WorkflowStatusDto;
import com.kanban.common.dto.WorkflowTransitionDto;
import com.kanban.server.model.BoardColumnEntity;
import com.kanban.server.model.BoardEntity;
import com.kanban.server.model.WorkflowEntity;
import com.kanban.server.model.WorkflowStatusEntity;
import com.kanban.server.model.WorkflowTransitionEntity;

import java.util.List;
import java.util.Map;

/**
 * Maps workflow, status, transition, board, and column entities to shared DTOs.
 */
public final class WorkflowMapper {

    private WorkflowMapper() {
    }

    public static WorkflowStatusDto toStatusDto(WorkflowStatusEntity entity) {
        return new WorkflowStatusDto(
                entity.getId(),
                entity.getWorkflow().getId(),
                entity.getCode(),
                entity.getName(),
                entity.getCategory(),
                entity.getColorHex(),
                entity.getSortOrder(),
                entity.isTerminal()
        );
    }

    public static WorkflowTransitionDto toTransitionDto(WorkflowTransitionEntity entity) {
        return new WorkflowTransitionDto(
                entity.getId(),
                entity.getWorkflow().getId(),
                entity.getFromStatus().getId(),
                entity.getFromStatus().getCode(),
                entity.getToStatus().getId(),
                entity.getToStatus().getCode(),
                entity.isRequiresApproval(),
                entity.getConditionExpr()
        );
    }

    public static WorkflowDto toWorkflowDto(
            WorkflowEntity entity,
            List<WorkflowStatusEntity> statuses,
            List<WorkflowTransitionEntity> transitions
    ) {
        return new WorkflowDto(
                entity.getId(),
                entity.getProject() != null ? entity.getProject().getId() : null,
                entity.getName(),
                entity.isTemplate(),
                entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                statuses.stream().map(WorkflowMapper::toStatusDto).toList(),
                transitions.stream().map(WorkflowMapper::toTransitionDto).toList()
        );
    }

    public static BoardColumnDto toColumnDto(BoardColumnEntity entity, long taskCount) {
        WorkflowStatusEntity status = entity.getStatus();
        return new BoardColumnDto(
                entity.getId(),
                entity.getBoard().getId(),
                status.getId(),
                status.getCode(),
                status.getCategory(),
                status.getColorHex(),
                entity.getName(),
                entity.getSortOrder(),
                entity.getWipLimit(),
                taskCount,
                entity.getVersion()
        );
    }

    public static BoardDto toBoardDto(
            BoardEntity entity,
            List<BoardColumnEntity> columns,
            Map<Long, Long> columnTaskCounts
    ) {
        List<BoardColumnDto> columnDtos = columns.stream()
                .map(col -> toColumnDto(col, columnTaskCounts.getOrDefault(col.getId(), 0L)))
                .toList();
        return new BoardDto(
                entity.getId(),
                entity.getProject().getId(),
                entity.getWorkflow().getId(),
                entity.getWorkflow().getName(),
                entity.getName(),
                entity.isTemplate(),
                entity.isArchived(),
                entity.getVersion(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                columnDtos
        );
    }
}
