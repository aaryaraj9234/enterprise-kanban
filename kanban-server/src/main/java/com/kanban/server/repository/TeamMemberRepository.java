package com.kanban.server.repository;

import com.kanban.server.model.TeamMemberEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TeamMemberRepository extends JpaRepository<TeamMemberEntity, Long> {

    Optional<TeamMemberEntity> findByTeamIdAndUserId(Long teamId, Long userId);

    @EntityGraph(attributePaths = "user")
    List<TeamMemberEntity> findAllByTeamIdOrderByAddedAtAsc(Long teamId);

    void deleteByTeamIdAndUserId(Long teamId, Long userId);
}
