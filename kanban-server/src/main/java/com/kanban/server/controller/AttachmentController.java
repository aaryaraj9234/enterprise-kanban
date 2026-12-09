package com.kanban.server.controller;

import com.kanban.common.dto.AttachmentDto;
import com.kanban.server.security.KanbanUserPrincipal;
import com.kanban.server.security.PrincipalUtil;
import com.kanban.server.service.AttachmentService;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * REST endpoints for sandboxed task attachment upload, listing, download, and deletion.
 */
@RestController
@RequestMapping("/api/v1")
public class AttachmentController {

    private final AttachmentService attachmentService;

    public AttachmentController(AttachmentService attachmentService) {
        this.attachmentService = attachmentService;
    }

    @GetMapping("/tasks/{taskId}/attachments")
    public ResponseEntity<List<AttachmentDto>> listAttachments(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long taskId
    ) {
        return ResponseEntity.ok(attachmentService.listAttachments(PrincipalUtil.requireUserId(principal), taskId));
    }

    @PostMapping(value = "/tasks/{taskId}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<AttachmentDto> uploadAttachment(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long taskId,
            @RequestParam("file") MultipartFile file
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(attachmentService.upload(PrincipalUtil.requireUserId(principal), taskId, file));
    }

    @GetMapping("/attachments/{attachmentId}/download")
    public ResponseEntity<Resource> downloadAttachment(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long attachmentId
    ) {
        AttachmentService.LoadedAttachment loaded = attachmentService.download(
                PrincipalUtil.requireUserId(principal), attachmentId);
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(loaded.metadata().getOriginalFilename(), StandardCharsets.UTF_8)
                .build();
        MediaType mediaType;
        try {
            mediaType = MediaType.parseMediaType(loaded.metadata().getContentType());
        } catch (Exception ignored) {
            mediaType = MediaType.APPLICATION_OCTET_STREAM;
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(mediaType)
                .contentLength(loaded.metadata().getSizeBytes())
                .body(loaded.resource());
    }

    @DeleteMapping("/attachments/{attachmentId}")
    public ResponseEntity<Void> deleteAttachment(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long attachmentId
    ) {
        attachmentService.deleteAttachment(PrincipalUtil.requireUserId(principal), attachmentId);
        return ResponseEntity.noContent().build();
    }
}
