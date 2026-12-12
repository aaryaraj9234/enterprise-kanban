package com.kanban.client.cache;

import com.kanban.client.api.SyncApiClient;
import com.kanban.common.dto.CreateCommentRequest;
import com.kanban.common.dto.ManualTimeEntryRequest;
import com.kanban.common.dto.MoveTaskRequest;
import com.kanban.common.dto.SyncOperationDto;
import com.kanban.common.dto.SyncResultDto;
import com.kanban.common.dto.UpdateTaskRequest;
import com.kanban.common.enums.SyncOperationType;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.UUID;

/**
 * Replays pending FIFO offline mutations on reconnection and updates SQLite queue state.
 */
public class SyncManager {

    private final LocalCacheService cacheService;
    private final SyncApiClient syncApiClient;
    private final ObjectMapper objectMapper;

    public SyncManager(LocalCacheService cacheService, SyncApiClient syncApiClient) {
        this(cacheService, syncApiClient, JsonMapper.builder().build());
    }

    public SyncManager(LocalCacheService cacheService, SyncApiClient syncApiClient, ObjectMapper objectMapper) {
        this.cacheService = cacheService;
        this.syncApiClient = syncApiClient;
        this.objectMapper = objectMapper;
    }

    public LocalCacheService cacheService() {
        return cacheService;
    }

    public String enqueueUpdateTask(Long taskId, UpdateTaskRequest request) {
        return enqueue(SyncOperationType.UPDATE_TASK, taskId, request.version(), request);
    }

    public String enqueueMoveTask(Long taskId, MoveTaskRequest request) {
        return enqueue(SyncOperationType.MOVE_TASK, taskId, request.version(), request);
    }

    public String enqueueAddComment(Long taskId, CreateCommentRequest request) {
        return enqueue(SyncOperationType.ADD_COMMENT, taskId, null, request);
    }

    public String enqueueLogTime(Long taskId, ManualTimeEntryRequest request) {
        return enqueue(SyncOperationType.LOG_TIME, taskId, null, request);
    }

    private String enqueue(SyncOperationType type, Long entityId, Long baseVersion, Object payload) {
        String opId = UUID.randomUUID().toString();
        String json = objectMapper.writeValueAsString(payload);
        cacheService.enqueueMutation(new SyncOperationDto(opId, type, entityId, baseVersion, json));
        return opId;
    }

    public List<SyncResultDto> flushPendingMutations(String accessToken) {
        List<SyncOperationDto> pending = cacheService.listPendingMutations();
        if (pending.isEmpty()) {
            return List.of();
        }
        List<SyncResultDto> results = syncApiClient.replayOperations(accessToken, pending);
        for (SyncResultDto result : results) {
            cacheService.recordMutationOutcome(result.operationId(), result.status(), result.message());
        }
        return results;
    }
}
