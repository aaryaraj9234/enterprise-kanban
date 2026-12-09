package com.kanban.server.repository;

import com.kanban.server.model.AutomationExecutionEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AutomationExecutionRepository extends JpaRepository<AutomationExecutionEntity, Long> {

    @EntityGraph(attributePaths = "rule")
    List<AutomationExecutionEntity> findAllByRuleIdOrderByExecutedAtDescIdDesc(Long ruleId);
}
