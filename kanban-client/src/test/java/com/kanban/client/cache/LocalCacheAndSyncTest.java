package com.kanban.client.cache;

import com.kanban.client.api.SyncApiClient;
import com.kanban.common.dto.BoardColumnDto;
import com.kanban.common.dto.BoardDto;
import com.kanban.common.dto.CreateCommentRequest;
import com.kanban.common.dto.ManualTimeEntryRequest;
import com.kanban.common.dto.MoveTaskRequest;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.SyncOperationDto;
import com.kanban.common.dto.SyncResultDto;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.dto.UpdateTaskRequest;
import com.kanban.common.dto.WorkspaceDto;
import com.kanban.common.enums.SyncOperationType;
import com.kanban.common.enums.SyncStatus;
import com.kanban.common.enums.TaskPriority;
import com.kanban.common.enums.TaskType;
import com.kanban.common.enums.WorkflowStatusCategory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LocalCacheAndSyncTest {

    @TempDir
    Path tempDir;

    @Test
    void cachesEntitiesOfflineAndFlushesFifoQueueViaSyncManager() {
        LocalCacheService cache = new LocalCacheService(tempDir.resolve("cache.db"));

        cache.cacheWorkspace(new WorkspaceDto(1L, 1L, "Core", null, null, false, 0L, Instant.now(), Instant.now()));
        cache.cacheProject(new ProjectDto(10L, 1L, "KAN", "Kanban", null, null, 1L, "pm",
                null, null, BigDecimal.ZERO, false, false, 0L, Instant.now(), Instant.now()));
        cache.cacheBoard(new BoardDto(20L, 10L, 1L, "Default", "Main Board", false, false, 0L,
                Instant.now(), Instant.now(),
                List.of(new BoardColumnDto(30L, 20L, 1L, "TO_DO", WorkflowStatusCategory.TODO,
                        "#3B82F6", "To Do", 0, null, 1L, 0L))));

        TaskDto task = new TaskDto(
                100L, "KAN-1", 10L, 20L, 30L, 1L, "TO_DO", "To Do", null,
                "Offline task", null, TaskType.STANDARD, TaskPriority.HIGH, null, null,
                null, BigDecimal.ZERO, 0, null, null, false, 1L, 1L, 2L, Instant.now(), Instant.now(),
                List.of(), List.of(), List.of(), 0, 0, 0, 0, 0, false
        );
        cache.cacheBoardTasks(20L, List.of(task));

        List<WorkspaceDto> cachedWs = cache.listCachedWorkspaces(1L);
        assertEquals(1, cachedWs.size());
        assertEquals("Core", cachedWs.get(0).name());

        List<ProjectDto> cachedProj = cache.listCachedProjects(1L, false);
        assertEquals(1, cachedProj.size());
        assertEquals("KAN", cachedProj.get(0).projectKey());

        List<BoardDto> cachedBoards = cache.listCachedBoards(10L, false);
        assertEquals(1, cachedBoards.size());
        assertEquals(1, cachedBoards.get(0).columns().size());

        List<TaskDto> cached = cache.listCachedBoardTasks(20L);
        assertEquals(1, cached.size());
        assertEquals("KAN-1", cached.get(0).taskKey());

        cache.enqueueMutation(new SyncOperationDto("op-1", SyncOperationType.UPDATE_TASK, 100L, 2L, "{}"));
        cache.enqueueMutation(new SyncOperationDto("op-2", SyncOperationType.ADD_COMMENT, 100L, null, "{}"));
        assertEquals(2, cache.listPendingMutations().size());

        SyncApiClient syncClient = mock(SyncApiClient.class);
        when(syncClient.replayOperations(eq("jwt"), anyList())).thenReturn(List.of(
                new SyncResultDto("op-1", SyncStatus.SYNCED, 3L, "Task updated"),
                new SyncResultDto("op-2", SyncStatus.CONFLICT, 3L, "Version conflict")
        ));

        SyncManager syncManager = new SyncManager(cache, syncClient);
        List<SyncResultDto> results = syncManager.flushPendingMutations("jwt");

        assertEquals(2, results.size());
        assertTrue(cache.listPendingMutations().isEmpty());

        List<LocalCacheService.QueuedMutationEntry> unresolved = cache.listQueuedMutations();
        assertEquals(1, unresolved.size());
        assertEquals("op-2", unresolved.get(0).operationId());
        assertEquals(SyncStatus.CONFLICT, unresolved.get(0).status());

        cache.retryMutation("op-2", 3L);
        assertEquals(1, cache.listPendingMutations().size());
        assertEquals(3L, cache.listPendingMutations().get(0).baseVersion());

        cache.discardMutation("op-2");
        assertTrue(cache.listQueuedMutations().isEmpty());

        syncManager.enqueueUpdateTask(100L, new UpdateTaskRequest("Offline edited", null, TaskType.STANDARD,
                TaskPriority.HIGH, null, null, null, null, null, null, null, null, 2L));
        syncManager.enqueueMoveTask(100L, new MoveTaskRequest(31L, 0, 2L));
        syncManager.enqueueAddComment(100L, new CreateCommentRequest(null, "Queued comment"));
        syncManager.enqueueLogTime(100L, new ManualTimeEntryRequest(Instant.now(), 45, "Offline work"));

        List<SyncOperationDto> enqueued = cache.listPendingMutations();
        assertEquals(4, enqueued.size());
        assertEquals(SyncOperationType.UPDATE_TASK, enqueued.get(0).operationType());
        assertEquals(SyncOperationType.MOVE_TASK, enqueued.get(1).operationType());
        assertEquals(SyncOperationType.ADD_COMMENT, enqueued.get(2).operationType());
        assertEquals(SyncOperationType.LOG_TIME, enqueued.get(3).operationType());
    }
}
