package com.kanban.client.cache;

import com.kanban.client.api.SyncApiClient;
import com.kanban.common.dto.SyncOperationDto;
import com.kanban.common.dto.SyncResultDto;

import java.util.List;

/**
 * Replays pending FIFO offline mutations on reconnection and updates SQLite queue state.
 */
public class SyncManager {

    private final LocalCacheService cacheService;
    private final SyncApiClient syncApiClient;

    public SyncManager(LocalCacheService cacheService, SyncApiClient syncApiClient) {
        this.cacheService = cacheService;
        this.syncApiClient = syncApiClient;
    }

    public LocalCacheService cacheService() {
        return cacheService;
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
