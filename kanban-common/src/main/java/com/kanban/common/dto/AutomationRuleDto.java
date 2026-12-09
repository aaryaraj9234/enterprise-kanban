package com.kanban.common.dto;

import com.kanban.common.enums.AutomationTriggerType;

import java.time.Instant;

/**
 * Automation rule definition scoped to a project.
 */
public record AutomationRuleDto(
        Long id,
        Long projectId,
        String name,
        AutomationTriggerType triggerType,
        String triggerConfigJson,
        String conditionsJson,
        String actionsJson,
        boolean enabled,
        Long createdBy,
        Long version,
        Instant createdAt,
        Instant updatedAt
) {
}
