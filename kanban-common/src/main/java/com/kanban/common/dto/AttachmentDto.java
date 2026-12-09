package com.kanban.common.dto;

import java.time.Instant;

/**
 * Task attachment metadata excluding server filesystem paths.
 */
public record AttachmentDto(
        Long id,
        Long taskId,
        Long uploadedBy,
        String uploadedByUsername,
        String originalFilename,
        String contentType,
        long sizeBytes,
        String sha256Hash,
        Instant createdAt
) {
}
