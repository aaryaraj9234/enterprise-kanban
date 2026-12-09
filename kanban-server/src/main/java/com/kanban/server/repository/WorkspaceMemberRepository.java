package com.kanban.server.repository;

import com.kanban.server.model.WorkspaceMemberEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WorkspaceMemberRepository extends JpaRepository<WorkspaceMemberEntity, Long> {

    Optional<WorkspaceMemberEntity> findByWorkspaceIdAndUserId(Long workspaceId, Long userId);

    @EntityGraph(attributePaths = "user")
    List<WorkspaceMemberEntity> findAllByWorkspaceIdOrderByJoinedAtAsc(Long workspaceId);

    void deleteByWorkspaceIdAndUserId(Long workspaceId, Long userId);
}
