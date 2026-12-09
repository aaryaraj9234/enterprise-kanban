package com.kanban.server.repository;

import com.kanban.common.enums.AutomationTriggerType;
import com.kanban.server.model.AutomationRuleEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AutomationRuleRepository extends JpaRepository<AutomationRuleEntity, Long> {

    List<AutomationRuleEntity> findAllByProjectIdOrderByNameAsc(Long projectId);

    List<AutomationRuleEntity> findAllByProjectIdAndTriggerTypeAndEnabledTrueOrderByIdAsc(
            Long projectId,
            AutomationTriggerType triggerType
    );
}
