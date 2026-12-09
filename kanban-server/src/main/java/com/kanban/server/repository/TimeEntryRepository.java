package com.kanban.server.repository;

import com.kanban.server.model.TimeEntryEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface TimeEntryRepository extends JpaRepository<TimeEntryEntity, Long> {

    @EntityGraph(attributePaths = {"task", "user"})
    List<TimeEntryEntity> findAllByTaskIdOrderByStartedAtDescIdDesc(Long taskId);

    @EntityGraph(attributePaths = {"task", "user"})
    Optional<TimeEntryEntity> findByUserIdAndRunningTrue(Long userId);

    @EntityGraph(attributePaths = {"task", "user"})
    List<TimeEntryEntity> findAllByUserIdAndStartedAtBetweenOrderByStartedAtDesc(
            Long userId,
            Instant from,
            Instant to
    );

    @Query("SELECT COALESCE(SUM(e.durationMinutes), 0) FROM TimeEntryEntity e WHERE e.task.id = :taskId AND e.running = false")
    long sumCompletedMinutesByTaskId(@Param("taskId") Long taskId);
}
