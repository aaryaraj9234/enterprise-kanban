package com.kanban.common.enums;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoleTest {

    @Test
    void roleHierarchyRespectsAuthorityLevels() {
        assertTrue(Role.SUPER_ADMIN.hasAtLeast(Role.ORG_ADMIN));
        assertTrue(Role.PROJECT_MANAGER.hasAtLeast(Role.TEAM_LEADER));
        assertTrue(Role.DEVELOPER.hasAtLeast(Role.DEVELOPER));
        assertFalse(Role.VIEWER.hasAtLeast(Role.DEVELOPER));
        assertFalse(Role.DEVELOPER.hasAtLeast(null));
    }
}
