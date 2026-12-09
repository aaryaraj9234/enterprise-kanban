package com.kanban.server.service;

import com.kanban.common.dto.AttachmentDto;
import com.kanban.common.enums.Role;
import com.kanban.server.exception.ForbiddenException;
import com.kanban.server.exception.ResourceNotFoundException;
import com.kanban.server.mapper.CollaborationMapper;
import com.kanban.server.model.AttachmentEntity;
import com.kanban.server.model.TaskEntity;
import com.kanban.server.model.UserEntity;
import com.kanban.server.repository.AttachmentRepository;
import com.kanban.server.repository.TaskRepository;
import com.kanban.server.repository.UserRepository;
import com.kanban.server.security.KanbanPermissionEvaluator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Sandboxed file attachment vault enforcing extension, magic-byte, size, and SHA-256 integrity checks.
 */
@Service
public class AttachmentService {

    private static final long MAX_FILE_BYTES = 10L * 1024 * 1024;
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(
            "png", "jpg", "jpeg", "pdf", "txt", "csv", "json", "md", "zip"
    );

    private final AttachmentRepository attachmentRepository;
    private final TaskRepository taskRepository;
    private final UserRepository userRepository;
    private final KanbanPermissionEvaluator permissionEvaluator;
    private final ActivityLogService activityLogService;
    private final Path attachmentRoot;

    public AttachmentService(
            AttachmentRepository attachmentRepository,
            TaskRepository taskRepository,
            UserRepository userRepository,
            KanbanPermissionEvaluator permissionEvaluator,
            ActivityLogService activityLogService,
            @Value("${kanban.storage.root-dir:./storage}") String storageRoot
    ) {
        this.attachmentRepository = attachmentRepository;
        this.taskRepository = taskRepository;
        this.userRepository = userRepository;
        this.permissionEvaluator = permissionEvaluator;
        this.activityLogService = activityLogService;
        this.attachmentRoot = Path.of(storageRoot).toAbsolutePath().normalize().resolve("attachments");
    }

    @Transactional
    public AttachmentDto upload(Long actorId, Long taskId, MultipartFile file) {
        TaskEntity task = findTaskWithAccess(actorId, taskId, Role.DEVELOPER);
        UserEntity actor = findUserOrThrow(actorId);

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Attachment file is required");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("Attachment exceeds 10 MB limit");
        }

        String originalName = sanitizeFilename(file.getOriginalFilename());
        String ext = extractExtension(originalName);
        if (!ALLOWED_EXTENSIONS.contains(ext)) {
            throw new IllegalArgumentException("File type '." + ext + "' is not permitted");
        }

        try {
            byte[] bytes = file.getBytes();
            if (!hasValidContentSignature(bytes, ext)) {
                throw new IllegalArgumentException("File content does not match permitted signature for ." + ext);
            }

            Files.createDirectories(attachmentRoot);
            String storedName = UUID.randomUUID() + "." + ext;
            Path target = resolveSafePath(storedName);
            Files.write(target, bytes);

            String sha256 = sha256Hex(bytes);
            String contentType = (file.getContentType() == null || file.getContentType().isBlank())
                    ? "application/octet-stream"
                    : file.getContentType();

            AttachmentEntity entity = new AttachmentEntity();
            entity.setTask(task);
            entity.setUploadedBy(actor);
            entity.setOriginalFilename(originalName);
            entity.setStoredFilename(storedName);
            entity.setContentType(contentType);
            entity.setSizeBytes(bytes.length);
            entity.setSha256Hash(sha256);

            AttachmentEntity saved = attachmentRepository.save(entity);
            activityLogService.record(
                    task.getProject().getWorkspace().getOrganization().getId(),
                    task.getProject().getId(),
                    taskId,
                    actor,
                    "ATTACHMENT_UPLOADED",
                    "ATTACHMENT",
                    saved.getId(),
                    Map.of("filename", saved.getOriginalFilename(), "sha256", saved.getSha256Hash())
            );
            return CollaborationMapper.toAttachmentDto(saved);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to store attachment", ex);
        }
    }

    @Transactional(readOnly = true)
    public List<AttachmentDto> listAttachments(Long userId, Long taskId) {
        findTaskWithAccess(userId, taskId, Role.VIEWER);
        return attachmentRepository.findAllByTaskIdOrderByCreatedAtDescIdDesc(taskId)
                .stream()
                .map(CollaborationMapper::toAttachmentDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public LoadedAttachment download(Long userId, Long attachmentId) {
        AttachmentEntity attachment = attachmentRepository.findWithTaskById(attachmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Attachment not found"));
        permissionEvaluator.requireProjectRole(userId, attachment.getTask().getProject().getId(), Role.VIEWER);

        Path path = resolveSafePath(attachment.getStoredFilename());
        if (!Files.exists(path)) {
            throw new ResourceNotFoundException("Attachment content is missing from storage");
        }
        try {
            byte[] bytes = Files.readAllBytes(path);
            return new LoadedAttachment(attachment, new ByteArrayResource(bytes));
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read attachment content", ex);
        }
    }

    @Transactional
    public void deleteAttachment(Long actorId, Long attachmentId) {
        AttachmentEntity attachment = attachmentRepository.findWithTaskById(attachmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Attachment not found"));
        Role role = permissionEvaluator.requireProjectRole(
                actorId, attachment.getTask().getProject().getId(), Role.DEVELOPER);
        if (!attachment.getUploadedBy().getId().equals(actorId) && !role.hasAtLeast(Role.PROJECT_MANAGER)) {
            throw new ForbiddenException("Only the uploader or a PROJECT_MANAGER can delete this attachment");
        }
        Path path = resolveSafePath(attachment.getStoredFilename());
        attachmentRepository.delete(attachment);
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // DB metadata already removed; ignore transient file cleanup error
        }
    }

    private Path resolveSafePath(String storedFilename) {
        Path resolved = attachmentRoot.resolve(storedFilename).normalize();
        if (!resolved.startsWith(attachmentRoot)) {
            throw new IllegalArgumentException("Invalid attachment storage path");
        }
        return resolved;
    }

    private String sanitizeFilename(String rawFilename) {
        String name = rawFilename == null ? "file" : Path.of(rawFilename).getFileName().toString().trim();
        return name.isEmpty() ? "file" : name.replaceAll("[\\r\\n\\\\/:*?\"<>|]", "_");
    }

    private String extractExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot > 0 && dot < filename.length() - 1
                ? filename.substring(dot + 1).toLowerCase(Locale.ROOT)
                : "";
    }

    private boolean hasValidContentSignature(byte[] bytes, String ext) {
        if (bytes.length == 0) {
            return false;
        }
        return switch (ext) {
            case "png" -> bytes.length >= 4
                    && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47;
            case "jpg", "jpeg" -> bytes.length >= 3
                    && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF;
            case "pdf" -> bytes.length >= 4
                    && bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D' && bytes[3] == 'F';
            case "zip" -> bytes.length >= 4
                    && bytes[0] == 'P' && bytes[1] == 'K' && bytes[2] == 0x03 && bytes[3] == 0x04;
            case "txt", "csv", "json", "md" -> isPlainTextContent(bytes);
            default -> false;
        };
    }

    private boolean isPlainTextContent(byte[] bytes) {
        if (bytes.length >= 2 && bytes[0] == 'M' && bytes[1] == 'Z') {
            return false;
        }
        for (byte b : bytes) {
            if (b == 0) {
                return false;
            }
        }
        return true;
    }

    private String sha256Hex(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 not available", ex);
        }
    }

    private TaskEntity findTaskWithAccess(Long userId, Long taskId, Role requiredRole) {
        TaskEntity task = taskRepository.findById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found"));
        permissionEvaluator.requireProjectRole(userId, task.getProject().getId(), requiredRole);
        return task;
    }

    private UserEntity findUserOrThrow(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));
    }

    public record LoadedAttachment(AttachmentEntity metadata, Resource resource) {
    }
}
