package com.kanban.server.mapper;

import com.kanban.common.dto.UserProfileDto;
import com.kanban.server.model.UserEntity;

/**
 * Maps {@link UserEntity} persistence records to safe {@link UserProfileDto} views.
 */
public final class UserMapper {

    private UserMapper() {
    }

    public static UserProfileDto toProfileDto(UserEntity user) {
        return new UserProfileDto(
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.getFullName(),
                user.getAvatarPath(),
                user.getSystemRole(),
                user.getAccountStatus().name(),
                user.getVersion(),
                user.getCreatedAt()
        );
    }
}
