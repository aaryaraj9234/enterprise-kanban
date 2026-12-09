package com.kanban.common.dto;

import com.kanban.common.enums.AutomationTriggerType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request to create or update a project automation rule.
 */
public record CreateAutomationRuleRequest(
        @NotBlank(message = "Rule name is required")
        @Size(min = 2, max = 150, message = "Rule name must be between 2 and 150 characters")
        String name,

        @NotNull(message = "Trigger type is required")
        AutomationTriggerType triggerType,

        String triggerConfigJson,

        @NotBlank(message = "Conditions JSON is required")
        String conditionsJson,

        @NotBlank(message = "Actions JSON is required")
        String actionsJson,

        boolean enabled
) {
}
