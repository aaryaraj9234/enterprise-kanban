package com.kanban.server.security;

import com.kanban.common.enums.Role;
import com.kanban.server.model.UserEntity;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

/**
 * Authenticated user principal stored in Spring SecurityContext.
 */
public record KanbanUserPrincipal(
        Long id,
        String username,
        Role systemRole,
        UserEntity.AccountStatus accountStatus
) implements UserDetails {

    public static KanbanUserPrincipal fromEntity(UserEntity user) {
        return new KanbanUserPrincipal(
                user.getId(),
                user.getUsername(),
                user.getSystemRole(),
                user.getAccountStatus()
        );
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + systemRole.name()));
    }

    @Override
    public String getPassword() {
        return "";
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public boolean isAccountNonLocked() {
        return accountStatus != UserEntity.AccountStatus.LOCKED;
    }

    @Override
    public boolean isEnabled() {
        return accountStatus == UserEntity.AccountStatus.ACTIVE;
    }
}
