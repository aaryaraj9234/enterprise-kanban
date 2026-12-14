package com.kanban.server.controller;

import com.kanban.common.dto.TaskDto;
import com.kanban.server.security.KanbanUserPrincipal;
import com.kanban.server.security.PrincipalUtil;
import com.kanban.server.service.ExportService;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * REST endpoints for exporting project tasks/KPI summaries as CSV/PDF and importing tasks via CSV.
 */
@RestController
@RequestMapping("/api/v1/projects/{projectId}")
public class ExportController {

    private final ExportService exportService;

    public ExportController(ExportService exportService) {
        this.exportService = exportService;
    }

    @GetMapping("/export/csv")
    public ResponseEntity<byte[]> exportCsv(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId
    ) {
        byte[] csv = exportService.exportProjectTasksCsv(PrincipalUtil.requireUserId(principal), projectId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("project-" + projectId + "-tasks.csv").build().toString())
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(csv);
    }

    @GetMapping("/export/pdf")
    public ResponseEntity<byte[]> exportPdf(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId
    ) {
        byte[] pdf = exportService.exportProjectReportPdf(PrincipalUtil.requireUserId(principal), projectId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("project-" + projectId + "-report.pdf").build().toString())
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    @GetMapping("/export/json")
    public ResponseEntity<byte[]> exportJsonBackup(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId
    ) {
        byte[] json = exportService.exportProjectBackupJson(PrincipalUtil.requireUserId(principal), projectId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("project-" + projectId + "-backup.json").build().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .body(json);
    }

    @PostMapping(value = "/boards/{boardId}/import/csv", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<List<TaskDto>> importCsv(
            @AuthenticationPrincipal KanbanUserPrincipal principal,
            @PathVariable Long projectId,
            @PathVariable Long boardId,
            @RequestParam("file") MultipartFile file
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(exportService.importTasksCsv(PrincipalUtil.requireUserId(principal), projectId, boardId, file));
    }
}
