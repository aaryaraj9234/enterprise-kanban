package com.kanban.server.service;

import com.kanban.common.dto.ManualTimeEntryRequest;
import com.kanban.common.dto.TimeEntryDto;
import com.kanban.common.enums.Role;
import com.kanban.server.exception.ConflictException;
import com.kanban.server.exception.ResourceNotFoundException;
import com.kanban.server.model.TaskEntity;
import com.kanban.server.model.TimeEntryEntity;
import com.kanban.server.model.UserEntity;
import com.kanban.server.repository.TaskRepository;
import com.kanban.server.repository.TimeEntryRepository;
import com.kanban.server.repository.UserRepository;
import com.kanban.server.security.KanbanPermissionEvaluator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * Manages live task timers, manual time entries, timesheets, and task {@code actualHours} rollups.
 */
@Service
public class TimeTrackingService {

    private final TimeEntryRepository timeEntryRepository;
    private final TaskRepository taskRepository;
    private final UserRepository userRepository;
    private final KanbanPermissionEvaluator permissionEvaluator;

    public TimeTrackingService(
            TimeEntryRepository timeEntryRepository,
            TaskRepository taskRepository,
            UserRepository userRepository,
            KanbanPermissionEvaluator permissionEvaluator
    ) {
        this.timeEntryRepository = timeEntryRepository;
        this.taskRepository = taskRepository;
        this.userRepository = userRepository;
        this.permissionEvaluator = permissionEvaluator;
    }

    @Transactional
    public TimeEntryDto startTimer(Long userId, Long taskId) {
        TaskEntity task = findTaskWithAccess(userId, taskId, Role.DEVELOPER);
        if (timeEntryRepository.findByUserIdAndRunningTrue(userId).isPresent()) {
            throw new ConflictException("You already have a running timer. Stop it before starting a new one.");
        }
        UserEntity user = findUserOrThrow(userId);
        TimeEntryEntity entry = new TimeEntryEntity();
        entry.setTask(task);
        entry.setUser(user);
        entry.setStartedAt(Instant.now());
        entry.setDurationMinutes(0);
        entry.setEntryType(TimeEntryEntity.EntryType.TIMER);
        entry.setRunning(true);
        return toDto(timeEntryRepository.save(entry));
    }

    @Transactional
    public TimeEntryDto stopTimer(Long userId, Long taskId) {
        TaskEntity task = findTaskWithAccess(userId, taskId, Role.DEVELOPER);
        TimeEntryEntity running = timeEntryRepository.findByUserIdAndRunningTrue(userId)
                .orElseThrow(() -> new ResourceNotFoundException("No active timer is running"));
        if (!running.getTask().getId().equals(taskId)) {
            throw new ConflictException("Active timer belongs to another task (" + running.getTask().getTaskKey() + ")");
        }

        Instant now = Instant.now();
        int minutes = Math.max(1, (int) Duration.between(running.getStartedAt(), now).toMinutes());
        running.setEndedAt(now);
        running.setDurationMinutes(minutes);
        running.setRunning(false);
        TimeEntryEntity saved = timeEntryRepository.saveAndFlush(running);

        recomputeTaskActualHours(task);
        return toDto(saved);
    }

    @Transactional
    public TimeEntryDto logManual(Long userId, Long taskId, ManualTimeEntryRequest request) {
        TaskEntity task = findTaskWithAccess(userId, taskId, Role.DEVELOPER);
        UserEntity user = findUserOrThrow(userId);

        TimeEntryEntity entry = new TimeEntryEntity();
        entry.setTask(task);
        entry.setUser(user);
        entry.setStartedAt(request.startedAt());
        entry.setEndedAt(request.startedAt().plus(request.durationMinutes(), ChronoUnit.MINUTES));
        entry.setDurationMinutes(request.durationMinutes());
        entry.setEntryType(TimeEntryEntity.EntryType.MANUAL);
        entry.setNote(request.note() == null || request.note().isBlank() ? null : request.note().trim());
        entry.setRunning(false);
        TimeEntryEntity saved = timeEntryRepository.saveAndFlush(entry);

        recomputeTaskActualHours(task);
        return toDto(saved);
    }

    @Transactional(readOnly = true)
    public List<TimeEntryDto> listTaskEntries(Long userId, Long taskId) {
        findTaskWithAccess(userId, taskId, Role.VIEWER);
        return timeEntryRepository.findAllByTaskIdOrderByStartedAtDescIdDesc(taskId)
                .stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<TimeEntryDto> getMyTimesheet(Long userId, Instant from, Instant to) {
        Instant start = from != null ? from : Instant.now().minus(7, ChronoUnit.DAYS);
        Instant end = to != null ? to : Instant.now().plus(1, ChronoUnit.DAYS);
        return timeEntryRepository.findAllByUserIdAndStartedAtBetweenOrderByStartedAtDesc(userId, start, end)
                .stream()
                .map(this::toDto)
                .toList();
    }

    private void recomputeTaskActualHours(TaskEntity task) {
        long totalMinutes = timeEntryRepository.sumCompletedMinutesByTaskId(task.getId());
        BigDecimal hours = BigDecimal.valueOf(totalMinutes)
                .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
        task.setActualHours(hours);
        taskRepository.saveAndFlush(task);
    }

    private TimeEntryDto toDto(TimeEntryEntity e) {
        return new TimeEntryDto(
                e.getId(),
                e.getTask().getId(),
                e.getTask().getTaskKey(),
                e.getUser().getId(),
                e.getUser().getUsername(),
                e.getStartedAt(),
                e.getEndedAt(),
                e.getDurationMinutes(),
                e.getEntryType().name(),
                e.getNote(),
                e.isRunning(),
                e.getCreatedAt()
        );
    }

    private TaskEntity findTaskWithAccess(Long userId, Long taskId, Role requiredRole) {
        TaskEntity task = taskRepository.findById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found"));
        permissionEvaluator.requireProjectRole(userId, task.getProject().getId(), requiredRole);
        return task;
    }

    private UserEntity findUserOrThrow(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));
    }
}
