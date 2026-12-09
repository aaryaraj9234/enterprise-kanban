package com.kanban.common.enums;

/**
 * Queued offline mutation operation types supported during reconnection sync.
 */
public enum SyncOperationType {
    UPDATE_TASK,
    MOVE_TASK,
    ADD_COMMENT,
    LOG_TIME
}
