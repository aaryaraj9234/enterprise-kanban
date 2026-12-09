package com.kanban.server.service;

import com.kanban.common.enums.NotificationType;
import com.kanban.common.enums.WorkflowStatusCategory;
import com.kanban.server.model.TaskEntity;
import com.kanban.server.model.UserEntity;
import com.kanban.server.repository.NotificationRepository;
import com.kanban.server.repository.TaskRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Scheduled job scanning approaching deadlines and overdue tasks to emit deduplicated alerts.
 */
@Service
public class DeadlineReminderScheduler {

    private final TaskRepository taskRepository;
    private final NotificationRepository notificationRepository;
    private final NotificationEngine notificationEngine;

    public DeadlineReminderScheduler(
            TaskRepository taskRepository,
            NotificationRepository notificationRepository,
            NotificationEngine notificationEngine
    ) {
        this.taskRepository = taskRepository;
        this.notificationRepository = notificationRepository;
        this.notificationEngine = notificationEngine;
    }

    @Scheduled(cron = "${kanban.scheduler.deadline-cron:0 0 */6 * * *}")
    @Transactional
    public int dispatchDeadlineAndOverdueReminders() {
        LocalDate today = LocalDate.now();
        LocalDate approachingCeiling = today.plusDays(1);
        Instant dedupeCutoff = Instant.now().minus(20, ChronoUnit.HOURS);

        List<TaskEntity> candidates = taskRepository
                .findAllByArchivedFalseAndDueDateIsNotNullAndDueDateLessThanEqual(approachingCeiling);

        int sent = 0;
        for (TaskEntity task : candidates) {
            if (task.getStatus().isTerminal() || task.getStatus().getCategory() == WorkflowStatusCategory.DONE) {
                continue;
            }
            boolean isOverdue = task.getDueDate().isBefore(today);
            NotificationType type = isOverdue ? NotificationType.TASK_OVERDUE : NotificationType.DEADLINE_APPROACHING;
            String title = isOverdue
                    ? "Overdue: " + task.getTaskKey()
                    : "Deadline approaching: " + task.getTaskKey();
            String message = isOverdue
                    ? task.getTaskKey() + " (" + task.getTitle() + ") was due on " + task.getDueDate()
                    : task.getTaskKey() + " (" + task.getTitle() + ") is due on " + task.getDueDate();

            Set<UserEntity> recipients = new LinkedHashSet<>(task.getAssignees());
            recipients.addAll(task.getWatchers());
            for (UserEntity recipient : recipients) {
                boolean alreadySent = notificationRepository
                        .existsByRecipientIdAndTypeAndEntityTypeAndEntityIdAndCreatedAtAfter(
                                recipient.getId(), type, "TASK", task.getId(), dedupeCutoff);
                if (!alreadySent) {
                    notificationEngine.notifyUser(recipient, type, title, message, "TASK", task.getId());
                    sent++;
                }
            }
        }
        return sent;
    }
}
