package com.kanban.server.service;

import com.kanban.common.dto.ActivityLogDto;
import com.kanban.common.enums.Role;
import com.kanban.server.mapper.TenantMapper;
import com.kanban.server.model.ActivityLogEntity;
import com.kanban.server.model.UserEntity;
import com.kanban.server.repository.ActivityLogRepository;
import com.kanban.server.security.KanbanPermissionEvaluator;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;

/**
 * Records and queries immutable audit/activity events across organizations and projects.
 */
@Service
public class ActivityLogService {

    private final ActivityLogRepository activityLogRepository;
    private final KanbanPermissionEvaluator permissionEvaluator;
    private final ObjectMapper objectMapper;

    public ActivityLogService(
            ActivityLogRepository activityLogRepository,
            KanbanPermissionEvaluator permissionEvaluator,
            ObjectMapper objectMapper
    ) {
        this.activityLogRepository = activityLogRepository;
        this.permissionEvaluator = permissionEvaluator;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public void record(
            Long organizationId,
            Long projectId,
            Long taskId,
            UserEntity actor,
            String action,
            String entityType,
            Long entityId,
            Map<String, Object> metadata
    ) {
        ActivityLogEntity entry = new ActivityLogEntity();
        entry.setOrganizationId(organizationId);
        entry.setProjectId(projectId);
        entry.setTaskId(taskId);
        entry.setActor(actor);
        entry.setAction(action);
        entry.setEntityType(entityType);
        entry.setEntityId(entityId);
        if (metadata != null && !metadata.isEmpty()) {
            entry.setDiffJson(objectMapper.writeValueAsString(metadata));
        }
        activityLogRepository.save(entry);
    }

    @Transactional(readOnly = true)
    public List<ActivityLogDto> listOrganizationActivity(Long userId, Long organizationId, int page, int size) {
        permissionEvaluator.requireOrganizationRole(userId, organizationId, Role.VIEWER);
        int boundedSize = Math.min(Math.max(size, 1), 100);
        return activityLogRepository
                .findAllByOrganizationIdOrderByCreatedAtDesc(organizationId, PageRequest.of(Math.max(page, 0), boundedSize))
                .stream()
                .map(TenantMapper::toActivityLogDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ActivityLogDto> listProjectActivity(Long userId, Long projectId, int page, int size) {
        permissionEvaluator.requireProjectRole(userId, projectId, Role.VIEWER);
        int boundedSize = Math.min(Math.max(size, 1), 100);
        return activityLogRepository
                .findAllByProjectIdOrderByCreatedAtDesc(projectId, PageRequest.of(Math.max(page, 0), boundedSize))
                .stream()
                .map(TenantMapper::toActivityLogDto)
                .toList();
    }
}
