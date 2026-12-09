package com.kanban.server.controller;

import com.kanban.common.dto.ChangePasswordRequest;
import com.kanban.common.dto.UpdateProfileRequest;
import com.kanban.common.dto.UserProfileDto;
import com.kanban.server.exception.UnauthorizedException;
import com.kanban.server.security.KanbanUserPrincipal;
import com.kanban.server.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/**
 * Authenticated user profile, password, and avatar management endpoints.
 */
@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/me")
    public ResponseEntity<UserProfileDto> getCurrentProfile(@AuthenticationPrincipal KanbanUserPrincipal principal) {
        return ResponseEntity.ok(userService.getProfile(requireUserId(principal)));
    }

    @PutMapping("/me")
    public ResponseEntity<UserProfileDto> updateCurrentProfile(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @Valid @RequestBody UpdateProfileRequest request
    ) {
        return ResponseEntity.ok(userService.updateProfile(requireUserId(principal), request));
    }

    @PutMapping("/me/password")
    public ResponseEntity<Map<String, String>> changePassword(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @Valid @RequestBody ChangePasswordRequest request
    ) {
        userService.changePassword(requireUserId(principal), request);
        return ResponseEntity.ok(Map.of("message", "Password updated successfully"));
    }

    @PostMapping(value = "/me/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UserProfileDto> uploadAvatar(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @RequestParam("file") MultipartFile file
    ) {
        return ResponseEntity.ok(userService.updateAvatar(requireUserId(principal), file));
    }

    private Long requireUserId(KanbanUserPrincipal principal) {
        if (principal == null || principal.id() == null) {
            throw new UnauthorizedException("Authentication is required");
        }
        return principal.id();
    }
}
