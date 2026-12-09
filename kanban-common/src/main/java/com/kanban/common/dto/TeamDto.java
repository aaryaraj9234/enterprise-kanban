package com.kanban.common.dto;

import java.time.Instant;
import java.util.List;

/**
 * Team representation including current member IDs or summaries.
 */
public record TeamDto(
        Long id,
        Long organizationId,
        String name,
        String description,
        Instant createdAt,
        List<MemberDto> members
) {
}
