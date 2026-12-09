package com.kanban.common.enums;

/**
 * Lifecycle status for an offline mutation queue entry.
 */
public enum SyncStatus {
    PENDING,
    SYNCED,
    CONFLICT,
    FAILED
}
