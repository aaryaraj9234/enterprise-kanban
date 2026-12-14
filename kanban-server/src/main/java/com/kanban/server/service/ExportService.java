package com.kanban.server.service;

import com.kanban.common.dto.AnalyticsOverviewDto;
import com.kanban.common.dto.BoardColumnDto;
import com.kanban.common.dto.BoardDto;
import com.kanban.common.dto.CreateBoardRequest;
import com.kanban.common.dto.CreateProjectRequest;
import com.kanban.common.dto.CreateTaskRequest;
import com.kanban.common.dto.ProjectDto;
import com.kanban.common.dto.TaskDto;
import com.kanban.common.enums.Role;
import com.kanban.common.enums.TaskPriority;
import com.kanban.common.enums.TaskType;
import com.kanban.server.exception.ResourceNotFoundException;
import com.kanban.server.model.BoardColumnEntity;
import com.kanban.server.model.BoardEntity;
import com.kanban.server.model.ProjectEntity;
import com.kanban.server.model.TaskEntity;
import com.kanban.server.repository.BoardColumnRepository;
import com.kanban.server.repository.BoardRepository;
import com.kanban.server.repository.ProjectRepository;
import com.kanban.server.repository.TaskRepository;
import com.kanban.server.security.KanbanPermissionEvaluator;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.csv.CSVRecord;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Exports project task lists and analytics summaries to CSV/PDF reports and imports tasks from CSV.
 */
@Service
public class ExportService {

    private static final int MAX_IMPORT_ROWS = 500;

    private final ProjectRepository projectRepository;
    private final BoardRepository boardRepository;
    private final BoardColumnRepository boardColumnRepository;
    private final TaskRepository taskRepository;
    private final ProjectService projectService;
    private final BoardService boardService;
    private final TaskService taskService;
    private final AnalyticsService analyticsService;
    private final KanbanPermissionEvaluator permissionEvaluator;
    private final ObjectMapper objectMapper;

    public ExportService(
            ProjectRepository projectRepository,
            BoardRepository boardRepository,
            BoardColumnRepository boardColumnRepository,
            TaskRepository taskRepository,
            ProjectService projectService,
            BoardService boardService,
            TaskService taskService,
            AnalyticsService analyticsService,
            KanbanPermissionEvaluator permissionEvaluator,
            ObjectMapper objectMapper
    ) {
        this.projectRepository = projectRepository;
        this.boardRepository = boardRepository;
        this.boardColumnRepository = boardColumnRepository;
        this.taskRepository = taskRepository;
        this.projectService = projectService;
        this.boardService = boardService;
        this.taskService = taskService;
        this.analyticsService = analyticsService;
        this.permissionEvaluator = permissionEvaluator;
        this.objectMapper = objectMapper;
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

    @Transactional
    public List<TaskDto> importTasksCsv(Long userId, Long projectId, Long boardId, MultipartFile file) {
        permissionEvaluator.requireProjectRole(userId, projectId, Role.DEVELOPER);
        BoardEntity board = boardRepository.findById(boardId)
                .orElseThrow(() -> new ResourceNotFoundException("Board not found"));
        if (!board.getProject().getId().equals(projectId)) {
            throw new IllegalArgumentException("Board does not belong to specified project");
        }
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("CSV file must not be empty");
        }

        CSVFormat format = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreHeaderCase(true)
                .setTrim(true)
                .get();

        List<TaskDto> imported = new ArrayList<>();
        try (InputStreamReader reader = new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8);
             CSVParser parser = format.parse(reader)) {
            for (CSVRecord record : parser) {
                if (imported.size() >= MAX_IMPORT_ROWS) {
                    throw new IllegalArgumentException("CSV import exceeds maximum of " + MAX_IMPORT_ROWS + " rows");
                }
                String title = readOptional(record, "Title");
                if (title == null || title.isBlank()) {
                    throw new IllegalArgumentException("Row " + record.getRecordNumber() + " is missing required Title column");
                }
                String description = readOptional(record, "Description");
                TaskPriority priority = parsePriority(readOptional(record, "Priority"));
                LocalDate dueDate = parseDate(readOptional(record, "Due Date"));
                BigDecimal estHours = parseDecimal(readOptional(record, "Estimated Hours"));

                CreateTaskRequest req = new CreateTaskRequest(
                        null, null, title, description, TaskType.STANDARD, priority,
                        null, dueDate, estHours, null, null, null, null, null
                );
                imported.add(taskService.createTask(userId, boardId, req));
            }
            return imported;
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("Failed to parse CSV import: " + ex.getMessage());
        }
    }

    private String readOptional(CSVRecord record, String header) {
        return record.isMapped(header) ? record.get(header) : null;
    }

    private TaskPriority parsePriority(String raw) {
        if (raw == null || raw.isBlank()) {
            return TaskPriority.MEDIUM;
        }
        return TaskPriority.valueOf(raw.trim().toUpperCase());
    }

    private LocalDate parseDate(String raw) {
        return (raw == null || raw.isBlank()) ? null : LocalDate.parse(raw.trim());
    }

    private BigDecimal parseDecimal(String raw) {
        return (raw == null || raw.isBlank()) ? null : new BigDecimal(raw.trim());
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

    @Transactional(readOnly = true)
    public byte[] exportProjectBackupJson(Long userId, Long projectId) {
        permissionEvaluator.requireProjectRole(userId, projectId, Role.PROJECT_MANAGER);
        ProjectEntity project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));
        List<BoardEntity> boards = boardRepository.findAllByProjectIdOrderByNameAsc(projectId);
        List<TaskEntity> tasks = taskRepository.findAllByProjectIdAndArchivedFalseOrderByIdAsc(projectId);

        Map<String, Object> projectMap = new LinkedHashMap<>();
        projectMap.put("id", project.getId());
        projectMap.put("projectKey", project.getProjectKey());
        projectMap.put("name", project.getName());
        projectMap.put("description", project.getDescription());
        projectMap.put("goal", project.getGoal());
        projectMap.put("template", project.isTemplate());
        projectMap.put("archived", project.isArchived());

        List<Map<String, Object>> boardSnapshots = new ArrayList<>();
        for (BoardEntity board : boards) {
            List<Map<String, Object>> colSnapshots = new ArrayList<>();
            for (BoardColumnEntity col : boardColumnRepository.findAllByBoardIdOrderBySortOrderAsc(board.getId())) {
                Map<String, Object> colMap = new LinkedHashMap<>();
                colMap.put("id", col.getId());
                colMap.put("name", col.getName());
                colMap.put("sortOrder", col.getSortOrder());
                colMap.put("wipLimit", col.getWipLimit());
                colMap.put("statusCode", col.getStatus().getCode());
                colSnapshots.add(colMap);
            }
            Map<String, Object> boardMap = new LinkedHashMap<>();
            boardMap.put("id", board.getId());
            boardMap.put("name", board.getName());
            boardMap.put("template", board.isTemplate());
            boardMap.put("archived", board.isArchived());
            boardMap.put("columns", colSnapshots);
            boardSnapshots.add(boardMap);
        }

        List<Map<String, Object>> taskSnapshots = new ArrayList<>();
        for (TaskEntity t : tasks) {
            Map<String, Object> taskMap = new LinkedHashMap<>();
            taskMap.put("id", t.getId());
            taskMap.put("taskKey", t.getTaskKey());
            taskMap.put("boardId", t.getBoard().getId());
            taskMap.put("columnId", t.getColumn().getId());
            taskMap.put("statusCode", t.getStatus().getCode());
            taskMap.put("title", t.getTitle());
            taskMap.put("description", t.getDescription());
            taskMap.put("taskType", t.getTaskType().name());
            taskMap.put("priority", t.getPriority().name());
            taskMap.put("startDate", t.getStartDate() != null ? t.getStartDate().toString() : null);
            taskMap.put("dueDate", t.getDueDate() != null ? t.getDueDate().toString() : null);
            taskMap.put("estimatedHours", t.getEstimatedHours());
            taskMap.put("actualHours", t.getActualHours());
            taskMap.put("recurrenceCron", t.getRecurrenceCron());
            taskMap.put("customFieldsJson", t.getCustomFieldsJson());
            taskSnapshots.add(taskMap);
        }

        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("exportedAt", Instant.now().toString());
        snapshot.put("project", projectMap);
        snapshot.put("boards", boardSnapshots);
        snapshot.put("tasks", taskSnapshots);

        return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(snapshot);
    }

    @Transactional
    @SuppressWarnings("unchecked")
    public ProjectDto importProjectBackupJson(
            Long userId,
            Long workspaceId,
            MultipartFile file,
            String overrideKey,
            String overrideName
    ) {
        permissionEvaluator.requireWorkspaceRole(userId, workspaceId, Role.PROJECT_MANAGER);
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Backup JSON file must not be empty");
        }

        Map<String, Object> root;
        try {
            root = objectMapper.readValue(file.getBytes(), new TypeReference<>() {});
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid backup JSON format: " + ex.getMessage());
        }

        Map<String, Object> projectMap = root.get("project") instanceof Map<?, ?> m
                ? (Map<String, Object>) m : Map.of();
        String key = (overrideKey != null && !overrideKey.isBlank())
                ? overrideKey.trim() : stringVal(projectMap.get("projectKey"));
        String name = (overrideName != null && !overrideName.isBlank())
                ? overrideName.trim() : stringVal(projectMap.get("name"));
        if (key == null || key.isBlank() || name == null || name.isBlank()) {
            throw new IllegalArgumentException("Backup snapshot requires projectKey and project name");
        }

        ProjectDto restoredProject = projectService.createProject(userId, workspaceId, new CreateProjectRequest(
                key.toUpperCase(),
                name,
                stringVal(projectMap.get("description")),
                stringVal(projectMap.get("goal")),
                null,
                null,
                null,
                boolVal(projectMap.get("template"))
        ));

        Map<Long, BoardDto> boardByOldId = new HashMap<>();
        BoardDto fallbackBoard = null;
        if (root.get("boards") instanceof List<?> boardsRaw) {
            for (Object item : boardsRaw) {
                if (!(item instanceof Map<?, ?> bm)) {
                    continue;
                }
                String boardName = stringVal(bm.get("name"));
                if (boardName == null || boardName.isBlank()) {
                    boardName = "Restored Board";
                }
                BoardDto createdBoard = boardService.createBoard(userId, restoredProject.id(),
                        new CreateBoardRequest(boardName, null, boolVal(bm.get("template"))));
                if (fallbackBoard == null) {
                    fallbackBoard = createdBoard;
                }
                Long oldId = longVal(bm.get("id"));
                if (oldId != null) {
                    boardByOldId.put(oldId, createdBoard);
                }
            }
        }
        if (fallbackBoard == null) {
            fallbackBoard = boardService.createBoard(userId, restoredProject.id(),
                    new CreateBoardRequest("Restored Board", null, false));
        }

        if (root.get("tasks") instanceof List<?> tasksRaw) {
            if (tasksRaw.size() > MAX_IMPORT_ROWS) {
                throw new IllegalArgumentException("Backup restore exceeds maximum of " + MAX_IMPORT_ROWS + " tasks");
            }
            for (Object item : tasksRaw) {
                if (!(item instanceof Map<?, ?> tm)) {
                    continue;
                }
                String title = stringVal(tm.get("title"));
                if (title == null || title.isBlank()) {
                    continue;
                }
                BoardDto targetBoard = boardByOldId.getOrDefault(longVal(tm.get("boardId")), fallbackBoard);
                Long targetColumnId = resolveColumnId(targetBoard, stringVal(tm.get("statusCode")));
                taskService.createTask(userId, targetBoard.id(), new CreateTaskRequest(
                        targetColumnId,
                        null,
                        title,
                        stringVal(tm.get("description")),
                        parseTaskType(stringVal(tm.get("taskType"))),
                        parsePriority(stringVal(tm.get("priority"))),
                        parseDate(stringVal(tm.get("startDate"))),
                        parseDate(stringVal(tm.get("dueDate"))),
                        parseDecimal(stringVal(tm.get("estimatedHours"))),
                        stringVal(tm.get("recurrenceCron")),
                        stringVal(tm.get("customFieldsJson")),
                        null,
                        null,
                        null
                ));
            }
        }
        return restoredProject;
    }

    private Long resolveColumnId(BoardDto board, String statusCode) {
        if (board.columns() == null || board.columns().isEmpty()) {
            return null;
        }
        if (statusCode != null) {
            for (BoardColumnDto col : board.columns()) {
                if (statusCode.equalsIgnoreCase(col.statusCode())) {
                    return col.id();
                }
            }
        }
        return board.columns().get(0).id();
    }

    private TaskType parseTaskType(String raw) {
        if (raw == null || raw.isBlank()) {
            return TaskType.STANDARD;
        }
        return TaskType.valueOf(raw.trim().toUpperCase());
    }

    private String stringVal(Object value) {
        return value == null ? null : value.toString();
    }

    private boolean boolVal(Object value) {
        return value instanceof Boolean b && b;
    }

    private Long longVal(Object value) {
        return value instanceof Number n ? n.longValue() : null;
    }
}
