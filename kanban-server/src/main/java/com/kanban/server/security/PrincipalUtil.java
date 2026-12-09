package com.kanban.server.security;

import com.kanban.server.exception.UnauthorizedException;

/**
 * Helper for extracting authenticated user identifiers in REST controllers.
 */
public final class PrincipalUtil {

    private PrincipalUtil() {
    }

    public static Long requireUserId(KanbanUserPrincipal principal) {
        if (principal == null || principal.id() == null) {
            throw new UnauthorizedException("Authentication is required");
        }
        return principal.id();
    }
}
