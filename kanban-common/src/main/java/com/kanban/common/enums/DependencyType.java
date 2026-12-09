package com.kanban.common.enums;

/**
 * Supported scheduling and blocking relationship types between two tasks.
 */
public enum DependencyType {
    FINISH_TO_START,
    START_TO_START,
    FINISH_TO_FINISH,
    START_TO_FINISH
}
