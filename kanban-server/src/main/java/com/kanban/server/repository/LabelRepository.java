package com.kanban.server.repository;

import com.kanban.server.model.LabelEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LabelRepository extends JpaRepository<LabelEntity, Long> {

    boolean existsByProjectIdAndNameIgnoreCase(Long projectId, String name);

    List<LabelEntity> findAllByProjectIdOrderByNameAsc(Long projectId);
}
