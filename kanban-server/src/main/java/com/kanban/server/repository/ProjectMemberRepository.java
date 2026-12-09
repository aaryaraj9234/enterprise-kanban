package com.kanban.server.repository;

import com.kanban.server.model.ProjectMemberEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ProjectMemberRepository extends JpaRepository<ProjectMemberEntity, Long> {

    Optional<ProjectMemberEntity> findByProjectIdAndUserId(Long projectId, Long userId);

    @EntityGraph(attributePaths = "user")
    List<ProjectMemberEntity> findAllByProjectIdOrderByJoinedAtAsc(Long projectId);

    void deleteByProjectIdAndUserId(Long projectId, Long userId);
}
