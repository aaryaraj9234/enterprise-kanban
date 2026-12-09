package com.kanban.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request to create a project-scoped label.
 */
public record CreateLabelRequest(
        @NotBlank(message = "Label name is required")
        @Size(min = 1, max = 64, message = "Label name must be between 1 and 64 characters")
        String name,

        @Pattern(regexp = "^#[0-9A-Fa-f]{6}$", message = "Color must be a 6-digit hex code like #3B82F6")
        String colorHex
) {
}
