package com.kanban.server.repository;

import com.kanban.server.model.OrganizationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface OrganizationRepository extends JpaRepository<OrganizationEntity, Long> {

    boolean existsBySlugIgnoreCase(String slug);

    Optional<OrganizationEntity> findBySlugIgnoreCase(String slug);

    @Query("SELECT o FROM OrganizationEntity o WHERE EXISTS (" +
            "SELECT 1 FROM OrganizationMemberEntity m WHERE m.organization = o AND m.user.id = :userId)")
    List<OrganizationEntity> findAllByMemberUserId(@Param("userId") Long userId);
}
