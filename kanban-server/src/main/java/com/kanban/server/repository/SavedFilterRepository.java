package com.kanban.server.repository;

import com.kanban.server.model.SavedFilterEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SavedFilterRepository extends JpaRepository<SavedFilterEntity, Long> {

    List<SavedFilterEntity> findAllByUserIdOrderByNameAsc(Long userId);
}
