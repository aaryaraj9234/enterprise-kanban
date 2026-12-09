package com.kanban.server.controller;

import com.kanban.common.dto.AutomationExecutionDto;
import com.kanban.common.dto.AutomationRuleDto;
import com.kanban.common.dto.CreateAutomationRuleRequest;
import com.kanban.server.security.KanbanUserPrincipal;
import com.kanban.server.security.PrincipalUtil;
import com.kanban.server.service.AutomationEngine;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST endpoints for project automation rules and execution history.
 */
@RestController
@RequestMapping("/api/v1")
public class AutomationController {

    private final AutomationEngine automationEngine;

    public AutomationController(AutomationEngine automationEngine) {
        this.automationEngine = automationEngine;
    }

    @PostMapping("/projects/{projectId}/automations")
    public ResponseEntity<AutomationRuleDto> createRule(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId,
            @Valid @RequestBody CreateAutomationRuleRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(automationEngine.createRule(PrincipalUtil.requireUserId(principal), projectId, request));
    }

    @GetMapping("/projects/{projectId}/automations")
    public ResponseEntity<List<AutomationRuleDto>> listRules(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId
    ) {
        return ResponseEntity.ok(automationEngine.listRules(PrincipalUtil.requireUserId(principal), projectId));
    }

    @PostMapping("/automations/{ruleId}/toggle")
    public ResponseEntity<AutomationRuleDto> setEnabled(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long ruleId,
            @RequestParam boolean enabled
    ) {
        return ResponseEntity.ok(automationEngine.setEnabled(PrincipalUtil.requireUserId(principal), ruleId, enabled));
    }

    @GetMapping("/automations/{ruleId}/executions")
    public ResponseEntity<List<AutomationExecutionDto>> listExecutions(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long ruleId
    ) {
        return ResponseEntity.ok(automationEngine.listExecutions(PrincipalUtil.requireUserId(principal), ruleId));
    }
}
