package com.kanban.server.service;

import com.kanban.common.dto.CreateTaskRequest;
import com.kanban.server.model.ActivityLogEntity;
import com.kanban.server.model.LabelEntity;
import com.kanban.server.model.TaskEntity;
import com.kanban.server.model.UserEntity;
import com.kanban.server.repository.ActivityLogRepository;
import com.kanban.server.repository.TaskRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

/**
 * Scheduled job evaluating active recurring tasks and spawning due non-recurring occurrences.
 */
@Service
public class RecurringTaskScheduler {

    private static final Logger log = LoggerFactory.getLogger(RecurringTaskScheduler.class);
    private static final String ACTION_RECURRING_TRIGGERED = "RECURRING_TASK_TRIGGERED";

    private final TaskRepository taskRepository;
    private final ActivityLogRepository activityLogRepository;
    private final ActivityLogService activityLogService;
    private final TaskService taskService;

    public RecurringTaskScheduler(
            TaskRepository taskRepository,
            ActivityLogRepository activityLogRepository,
            ActivityLogService activityLogService,
            TaskService taskService
    ) {
        this.taskRepository = taskRepository;
        this.activityLogRepository = activityLogRepository;
        this.activityLogService = activityLogService;
        this.taskService = taskService;
    }

    @Scheduled(cron = "${kanban.scheduler.recurring-cron:0 * * * * *}")
    @Transactional
    public int processRecurringTasks() {
        return processRecurringTasksAt(Instant.now());
    }

    @Transactional
    public int processRecurringTasksAt(Instant evaluationInstant) {
        List<TaskEntity> templates = taskRepository.findAllByArchivedFalseAndRecurrenceCronIsNotNull();
        int spawned = 0;

        for (TaskEntity template : templates) {
            String rawCron = template.getRecurrenceCron();
            if (rawCron == null || rawCron.isBlank() || !CronExpression.isValidExpression(rawCron)) {
                continue;
            }
            CronExpression cron = CronExpression.parse(rawCron);
            Instant lastTrigger = activityLogRepository
                    .findTopByEntityTypeAndEntityIdAndActionOrderByCreatedAtDesc(
                            "TASK", template.getId(), ACTION_RECURRING_TRIGGERED)
                    .map(ActivityLogEntity::getCreatedAt)
                    .orElse(template.getCreatedAt());
            if (lastTrigger == null) {
                lastTrigger = evaluationInstant;
            }

            ZonedDateTime nextRun = cron.next(ZonedDateTime.ofInstant(lastTrigger, ZoneId.systemDefault()));
            if (nextRun == null || nextRun.toInstant().isAfter(evaluationInstant)) {
                continue;
            }

            try {
                LocalDate occurrenceDueDate = nextRun.toLocalDate();
                CreateTaskRequest req = new CreateTaskRequest(
                        template.getColumn().getId(),
                        null,
                        template.getTitle() + " (" + occurrenceDueDate + ")",
                        template.getDescription(),
                        template.getTaskType(),
                        template.getPriority(),
                        occurrenceDueDate,
                        occurrenceDueDate,
                        template.getEstimatedHours(),
                        null,
                        template.getCustomFieldsJson(),
                        template.getAssignees().stream().map(UserEntity::getId).toList(),
                        template.getWatchers().stream().map(UserEntity::getId).toList(),
                        template.getLabels().stream().map(LabelEntity::getId).toList()
                );
                taskService.createTask(template.getCreatedBy().getId(), template.getBoard().getId(), req);
                activityLogService.record(
                        template.getProject().getWorkspace().getOrganization().getId(),
                        template.getProject().getId(),
                        template.getId(),
                        template.getCreatedBy(),
                        ACTION_RECURRING_TRIGGERED,
                        "TASK",
                        template.getId(),
                        Map.of("taskKey", template.getTaskKey(), "cron", rawCron)
                );
                spawned++;
            } catch (Exception ex) {
                log.warn("Failed to spawn recurring occurrence for task {}: {}",
                        template.getTaskKey(), ex.getMessage());
            }
        }
        return spawned;
    }
}
