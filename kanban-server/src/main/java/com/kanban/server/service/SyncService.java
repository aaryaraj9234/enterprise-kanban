package com.kanban.server.service;

import com.kanban.common.dto.CreateCommentRequest;
import com.kanban.common.dto.ManualTimeEntryRequest;
import com.kanban.common.dto.MoveTaskRequest;
import com.kanban.common.dto.SyncOperationDto;
import com.kanban.common.dto.SyncResultDto;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.dto.UpdateTaskRequest;
import com.kanban.common.enums.SyncStatus;
import com.kanban.server.exception.ConflictException;
import com.kanban.server.model.TaskEntity;
import com.kanban.server.repository.TaskRepository;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

/**
 * Replays queued offline client mutations sequentially with optimistic lock conflict detection.
 */
@Service
public class SyncService {

    private final TaskService taskService;
    private final CommentService commentService;
    private final TimeTrackingService timeTrackingService;
    private final TaskRepository taskRepository;
    private final ObjectMapper objectMapper;

    public SyncService(
            TaskService taskService,
            CommentService commentService,
            TimeTrackingService timeTrackingService,
            TaskRepository taskRepository,
            ObjectMapper objectMapper
    ) {
        this.taskService = taskService;
        this.commentService = commentService;
        this.timeTrackingService = timeTrackingService;
        this.taskRepository = taskRepository;
        this.objectMapper = objectMapper;
    }

    public List<SyncResultDto> replayOperations(Long userId, List<SyncOperationDto> operations) {
        List<SyncResultDto> results = new ArrayList<>();
        for (SyncOperationDto op : operations) {
            results.add(replaySingle(userId, op));
        }
        return results;
    }

    private SyncResultDto replaySingle(Long userId, SyncOperationDto op) {
        try {
            return switch (op.operationType()) {
                case UPDATE_TASK -> {
                    UpdateTaskRequest req = objectMapper.readValue(op.payloadJson(), UpdateTaskRequest.class);
                    UpdateTaskRequest versioned = new UpdateTaskRequest(
                            req.title(), req.description(), req.taskType(), req.priority(),
                            req.startDate(), req.dueDate(), req.estimatedHours(), req.recurrenceCron(),
                            req.customFieldsJson(), req.assigneeIds(), req.watcherIds(), req.labelIds(),
                            op.baseVersion() != null ? op.baseVersion() : req.version()
                    );
                    TaskDto updated = taskService.updateTask(userId, op.entityId(), versioned);
                    yield new SyncResultDto(op.operationId(), SyncStatus.SYNCED, updated.version(), "Task updated");
                }
                case MOVE_TASK -> {
                    MoveTaskRequest req = objectMapper.readValue(op.payloadJson(), MoveTaskRequest.class);
                    MoveTaskRequest versioned = new MoveTaskRequest(
                            req.targetColumnId(),
                            req.targetPositionIndex(),
                            op.baseVersion() != null ? op.baseVersion() : req.version()
                    );
                    TaskDto moved = taskService.moveTask(userId, op.entityId(), versioned);
                    yield new SyncResultDto(op.operationId(), SyncStatus.SYNCED, moved.version(), "Task moved");
                }
                case ADD_COMMENT -> {
                    CreateCommentRequest req = objectMapper.readValue(op.payloadJson(), CreateCommentRequest.class);
                    commentService.addComment(userId, op.entityId(), req);
                    yield new SyncResultDto(op.operationId(), SyncStatus.SYNCED, null, "Comment added");
                }
                case LOG_TIME -> {
                    ManualTimeEntryRequest req = objectMapper.readValue(op.payloadJson(), ManualTimeEntryRequest.class);
                    timeTrackingService.logManual(userId, op.entityId(), req);
                    yield new SyncResultDto(op.operationId(), SyncStatus.SYNCED, null, "Time entry logged");
                }
            };
        } catch (ConflictException | OptimisticLockingFailureException ex) {
            Long currentVersion = taskRepository.findById(op.entityId()).map(TaskEntity::getVersion).orElse(null);
            return new SyncResultDto(op.operationId(), SyncStatus.CONFLICT, currentVersion, ex.getMessage());
        } catch (Exception ex) {
            return new SyncResultDto(op.operationId(), SyncStatus.FAILED, null, ex.getMessage());
        }
    }
}
