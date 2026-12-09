package com.kanban.server.service;

import com.kanban.common.dto.ChangePasswordRequest;
import com.kanban.common.dto.UpdateProfileRequest;
import com.kanban.common.dto.UserProfileDto;
import com.kanban.server.exception.ConflictException;
import com.kanban.server.exception.ResourceNotFoundException;
import com.kanban.server.exception.UnauthorizedException;
import com.kanban.server.mapper.UserMapper;
import com.kanban.server.model.UserEntity;
import com.kanban.server.repository.RefreshTokenRepository;
import com.kanban.server.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;

/**
 * Manages authenticated user profiles, password updates, and validated avatar storage.
 */
@Service
public class UserService {

    private static final long MAX_AVATAR_BYTES = 2 * 1024 * 1024;
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of("png", "jpg", "jpeg");

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final Path avatarStorageDir;

    public UserService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            @Value("${kanban.storage.root-dir:./storage}") String storageRoot
    ) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.avatarStorageDir = Path.of(storageRoot).toAbsolutePath().normalize().resolve("avatars");
    }

    @Transactional(readOnly = true)
    public UserProfileDto getProfile(Long userId) {
        return UserMapper.toProfileDto(findUserOrThrow(userId));
    }

    @Transactional
    public UserProfileDto updateProfile(Long userId, UpdateProfileRequest request) {
        UserEntity user = findUserOrThrow(userId);
        String newEmail = request.email().trim().toLowerCase();
        if (!user.getEmail().equalsIgnoreCase(newEmail) && userRepository.existsByEmailIgnoreCase(newEmail)) {
            throw new ConflictException("Email is already in use by another account");
        }
        user.setFullName(request.fullName().trim());
        user.setEmail(newEmail);
        return UserMapper.toProfileDto(userRepository.save(user));
    }

    @Transactional
    public void changePassword(Long userId, ChangePasswordRequest request) {
        UserEntity user = findUserOrThrow(userId);
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new UnauthorizedException("Current password is incorrect");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);
        refreshTokenRepository.revokeAllActiveForUser(userId);
    }

    @Transactional
    public UserProfileDto updateAvatar(Long userId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Avatar file is required");
        }
        if (file.getSize() > MAX_AVATAR_BYTES) {
            throw new IllegalArgumentException("Avatar file exceeds 2 MB limit");
        }

        String originalName = file.getOriginalFilename() == null ? "" : Path.of(file.getOriginalFilename()).getFileName().toString();
        int dotIdx = originalName.lastIndexOf('.');
        String ext = dotIdx > 0 ? originalName.substring(dotIdx + 1).toLowerCase() : "";
        if (!ALLOWED_EXTENSIONS.contains(ext)) {
            throw new IllegalArgumentException("Only PNG and JPEG avatar images are permitted");
        }

        try {
            byte[] bytes = file.getBytes();
            if (!hasValidImageMagicBytes(bytes, ext)) {
                throw new IllegalArgumentException("File content does not match allowed image format");
            }
            Files.createDirectories(avatarStorageDir);
            String storedFilename = UUID.randomUUID() + "." + ext;
            Path target = avatarStorageDir.resolve(storedFilename).normalize();
            if (!target.startsWith(avatarStorageDir)) {
                throw new IllegalArgumentException("Invalid storage path");
            }
            Files.write(target, bytes);

            UserEntity user = findUserOrThrow(userId);
            user.setAvatarPath("avatars/" + storedFilename);
            return UserMapper.toProfileDto(userRepository.save(user));
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to store avatar image", ex);
        }
    }

    private UserEntity findUserOrThrow(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));
    }

    private boolean hasValidImageMagicBytes(byte[] bytes, String ext) {
        if (bytes.length < 4) {
            return false;
        }
        if ("png".equals(ext)) {
            return (bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47;
        }
        return (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF;
    }
}
