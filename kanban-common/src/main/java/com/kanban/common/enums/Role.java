package com.kanban.common.enums;

/**
 * Platform and tenant authorization roles ordered from highest to lowest authority.
 */
public enum Role {
    SUPER_ADMIN(6),
    ORG_ADMIN(5),
    PROJECT_MANAGER(4),
    TEAM_LEADER(3),
    DEVELOPER(2),
    VIEWER(1);

    private final int level;

    Role(int level) {
        this.level = level;
    }

    public int level() {
        return level;
    }

    public boolean hasAtLeast(Role requiredRole) {
        if (requiredRole == null) {
            return false;
        }
        return this.level >= requiredRole.level;
    }
}
