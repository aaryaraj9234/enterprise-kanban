package com.kanban.server.service;

import com.kanban.common.dto.AnalyticsOverviewDto;
import com.kanban.common.enums.Role;
import com.kanban.server.exception.ResourceNotFoundException;
import com.kanban.server.model.ProjectEntity;
import com.kanban.server.model.TaskEntity;
import com.kanban.server.repository.ProjectRepository;
import com.kanban.server.repository.TaskRepository;
import com.kanban.server.security.KanbanPermissionEvaluator;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Exports project task lists and analytics summaries to CSV and PDF reports.
 */
@Service
public class ExportService {

    private final ProjectRepository projectRepository;
    private final TaskRepository taskRepository;
    private final AnalyticsService analyticsService;
    private final KanbanPermissionEvaluator permissionEvaluator;

    public ExportService(
            ProjectRepository projectRepository,
            TaskRepository taskRepository,
            AnalyticsService analyticsService,
            KanbanPermissionEvaluator permissionEvaluator
    ) {
        this.projectRepository = projectRepository;
        this.taskRepository = taskRepository;
        this.analyticsService = analyticsService;
        this.permissionEvaluator = permissionEvaluator;
    }

    @Transactional(readOnly = true)
    public byte[] exportProjectTasksCsv(Long userId, Long projectId) {
        permissionEvaluator.requireProjectRole(userId, projectId, Role.VIEWER);
        List<TaskEntity> tasks = taskRepository.findAllByProjectIdAndArchivedFalseOrderByIdAsc(projectId);

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader("Task Key", "Title", "Status", "Priority", "Due Date", "Estimated Hours", "Actual Hours")
                .get();
        try (StringWriter writer = new StringWriter(); CSVPrinter printer = new CSVPrinter(writer, format)) {
            for (TaskEntity t : tasks) {
                printer.printRecord(
                        t.getTaskKey(),
                        t.getTitle(),
                        t.getStatus().getName(),
                        t.getPriority().name(),
                        t.getDueDate() != null ? t.getDueDate().toString() : "",
                        t.getEstimatedHours() != null ? t.getEstimatedHours().toPlainString() : "",
                        t.getActualHours() != null ? t.getActualHours().toPlainString() : "0.00"
                );
            }
            printer.flush();
            return writer.toString().getBytes(StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to generate CSV export", ex);
        }
    }

    @Transactional(readOnly = true)
    public byte[] exportProjectReportPdf(Long userId, Long projectId) {
        permissionEvaluator.requireProjectRole(userId, projectId, Role.VIEWER);
        ProjectEntity project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));
        AnalyticsOverviewDto overview = analyticsService.getProjectOverview(userId, projectId, null, null);
        List<TaskEntity> tasks = taskRepository.findAllByProjectIdAndArchivedFalseOrderByIdAsc(projectId);

        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);

            PDType1Font boldFont = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            PDType1Font bodyFont = new PDType1Font(Standard14Fonts.FontName.HELVETICA);

            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(boldFont, 16);
                cs.newLineAtOffset(50, 740);
                cs.showText(sanitizePdfText("Enterprise Kanban Report: " + project.getName()
                        + " [" + project.getProjectKey() + "]"));
                cs.setFont(bodyFont, 11);
                cs.newLineAtOffset(0, -24);
                cs.showText(String.format(
                        "Tasks: %d total | Completed: %d (%.1f%%) | Overdue: %d | Blocked: %d",
                        overview.totalTasks(), overview.completedTasks(),
                        overview.completionRatePercent(), overview.overdueTasks(), overview.blockedTasks()));
                cs.newLineAtOffset(0, -18);
                cs.showText("Estimated Hours: " + overview.totalEstimatedHours()
                        + " | Actual Hours: " + overview.totalActualHours());
                cs.newLineAtOffset(0, -24);

                int limit = Math.min(tasks.size(), 25);
                for (int i = 0; i < limit; i++) {
                    TaskEntity t = tasks.get(i);
                    cs.showText(sanitizePdfText(
                            t.getTaskKey() + " | " + t.getStatus().getName() + " | "
                                    + t.getPriority().name() + " | " + t.getTitle()));
                    cs.newLineAtOffset(0, -16);
                }
                cs.endText();
            }
            doc.save(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to generate PDF report", ex);
        }
    }

    private String sanitizePdfText(String text) {
        if (text == null) {
            return "";
        }
        String ascii = text.replaceAll("[^\\x20-\\x7E]", " ");
        return ascii.length() <= 100 ? ascii : ascii.substring(0, 100);
    }
}
