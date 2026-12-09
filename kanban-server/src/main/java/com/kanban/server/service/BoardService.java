package com.kanban.server.service;

import com.kanban.common.dto.BoardColumnDto;
import com.kanban.common.dto.BoardDto;
import com.kanban.common.dto.CreateBoardColumnRequest;
import com.kanban.common.dto.CreateBoardRequest;
import com.kanban.common.dto.DuplicateBoardRequest;
import com.kanban.common.dto.ReorderBoardColumnsRequest;
import com.kanban.common.dto.UpdateBoardColumnRequest;
import com.kanban.common.enums.Role;
import com.kanban.server.exception.ConflictException;
import com.kanban.server.exception.ResourceNotFoundException;
import com.kanban.server.mapper.WorkflowMapper;
import com.kanban.server.model.BoardColumnEntity;
import com.kanban.server.model.BoardEntity;
import com.kanban.server.model.ProjectEntity;
import com.kanban.server.model.UserEntity;
import com.kanban.server.model.WorkflowEntity;
import com.kanban.server.model.WorkflowStatusEntity;
import com.kanban.server.repository.BoardColumnRepository;
import com.kanban.server.repository.BoardRepository;
import com.kanban.server.repository.ProjectRepository;
import com.kanban.server.repository.TaskRepository;
import com.kanban.server.repository.UserRepository;
import com.kanban.server.repository.WorkflowRepository;
import com.kanban.server.repository.WorkflowStatusRepository;
import com.kanban.server.security.KanbanPermissionEvaluator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Manages Kanban boards, columns, column ordering, WIP limits, duplication, and archiving.
 */
@Service
public class BoardService {

    private final BoardRepository boardRepository;
    private final BoardColumnRepository columnRepository;
    private final ProjectRepository projectRepository;
    private final TaskRepository taskRepository;
    private final WorkflowRepository workflowRepository;
    private final WorkflowStatusRepository statusRepository;
    private final UserRepository userRepository;
    private final WorkflowService workflowService;
    private final KanbanPermissionEvaluator permissionEvaluator;
    private final ActivityLogService activityLogService;

    public BoardService(
            BoardRepository boardRepository,
            BoardColumnRepository columnRepository,
            ProjectRepository projectRepository,
            TaskRepository taskRepository,
            WorkflowRepository workflowRepository,
            WorkflowStatusRepository statusRepository,
            UserRepository userRepository,
            WorkflowService workflowService,
            KanbanPermissionEvaluator permissionEvaluator,
            ActivityLogService activityLogService
    ) {
        this.boardRepository = boardRepository;
        this.columnRepository = columnRepository;
        this.projectRepository = projectRepository;
        this.taskRepository = taskRepository;
        this.workflowRepository = workflowRepository;
        this.statusRepository = statusRepository;
        this.userRepository = userRepository;
        this.workflowService = workflowService;
        this.permissionEvaluator = permissionEvaluator;
        this.activityLogService = activityLogService;
    }

    @Transactional
    public BoardDto createBoard(Long actorId, Long projectId, CreateBoardRequest request) {
        permissionEvaluator.requireProjectRole(actorId, projectId, Role.PROJECT_MANAGER);
        ProjectEntity project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found"));
        WorkflowEntity workflow = resolveWorkflowForProject(project, request.workflowId());

        BoardEntity board = new BoardEntity();
        board.setProject(project);
        board.setWorkflow(workflow);
        board.setName(request.name().trim());
        board.setTemplate(request.template());
        BoardEntity savedBoard = boardRepository.save(board);

        List<WorkflowStatusEntity> statuses = statusRepository.findAllByWorkflowIdOrderBySortOrderAscIdAsc(workflow.getId());
        for (int i = 0; i < statuses.size(); i++) {
            WorkflowStatusEntity status = statuses.get(i);
            BoardColumnEntity col = new BoardColumnEntity();
            col.setBoard(savedBoard);
            col.setStatus(status);
            col.setName(status.getName());
            col.setSortOrder(i);
            columnRepository.save(col);
        }

        activityLogService.record(
                project.getWorkspace().getOrganization().getId(), projectId, null, findUserOrThrow(actorId),
                "BOARD_CREATED", "BOARD", savedBoard.getId(),
                Map.of("name", savedBoard.getName())
        );
        return toBoardDto(savedBoard);
    }

    @Transactional(readOnly = true)
    public List<BoardDto> listBoards(Long userId, Long projectId, boolean includeArchived) {
        permissionEvaluator.requireProjectRole(userId, projectId, Role.VIEWER);
        List<BoardEntity> boards = includeArchived
                ? boardRepository.findAllByProjectIdOrderByNameAsc(projectId)
                : boardRepository.findAllByProjectIdAndArchivedFalseOrderByNameAsc(projectId);
        return boards.stream().map(this::toBoardDto).toList();
    }

    @Transactional(readOnly = true)
    public BoardDto getBoard(Long userId, Long boardId) {
        BoardEntity board = findBoardWithAccess(userId, boardId, Role.VIEWER);
        return toBoardDto(board);
    }

    @Transactional
    public BoardColumnDto addColumn(Long actorId, Long boardId, CreateBoardColumnRequest request) {
        BoardEntity board = findBoardWithAccess(actorId, boardId, Role.PROJECT_MANAGER);
        WorkflowStatusEntity status = statusRepository.findById(request.statusId())
                .orElseThrow(() -> new ResourceNotFoundException("Workflow status not found"));
        if (!status.getWorkflow().getId().equals(board.getWorkflow().getId())) {
            throw new IllegalArgumentException("Status does not belong to the board's workflow");
        }

        List<BoardColumnEntity> existing = columnRepository.findAllByBoardIdOrderBySortOrderAsc(boardId);
        int nextOrder = existing.isEmpty() ? 0 : existing.get(existing.size() - 1).getSortOrder() + 1;

        BoardColumnEntity col = new BoardColumnEntity();
        col.setBoard(board);
        col.setStatus(status);
        col.setName(request.name().trim());
        col.setSortOrder(nextOrder);
        col.setWipLimit(request.wipLimit());
        return WorkflowMapper.toColumnDto(columnRepository.save(col), 0L);
    }

    @Transactional
    public BoardColumnDto updateColumn(
            Long actorId,
            Long boardId,
            Long columnId,
            UpdateBoardColumnRequest request
    ) {
        findBoardWithAccess(actorId, boardId, Role.PROJECT_MANAGER);
        BoardColumnEntity col = columnRepository.findById(columnId)
                .orElseThrow(() -> new ResourceNotFoundException("Board column not found"));
        if (!col.getBoard().getId().equals(boardId)) {
            throw new ResourceNotFoundException("Column does not belong to this board");
        }
        if (request.version() != null && !request.version().equals(col.getVersion())) {
            throw new ConflictException("Board column was modified concurrently. Refresh and retry.");
        }
        col.setName(request.name().trim());
        col.setWipLimit(request.wipLimit());
        return WorkflowMapper.toColumnDto(columnRepository.saveAndFlush(col), 0L);
    }

    @Transactional
    public BoardDto reorderColumns(Long actorId, Long boardId, ReorderBoardColumnsRequest request) {
        BoardEntity board = findBoardWithAccess(actorId, boardId, Role.PROJECT_MANAGER);
        List<BoardColumnEntity> columns = columnRepository.findAllByBoardIdOrderBySortOrderAsc(boardId);
        List<Long> requestedIds = request.orderedColumnIds();

        Set<Long> existingIds = columns.stream().map(BoardColumnEntity::getId).collect(Collectors.toSet());
        Set<Long> requestedSet = new HashSet<>(requestedIds);
        if (requestedIds.size() != existingIds.size() || !existingIds.equals(requestedSet)) {
            throw new IllegalArgumentException("Reorder request must include every column of the board exactly once");
        }

        Map<Long, BoardColumnEntity> byId = columns.stream()
                .collect(Collectors.toMap(BoardColumnEntity::getId, Function.identity()));

        // Two-phase negative-offset update avoids violating uk_board_col_order(board_id, sort_order)
        for (int i = 0; i < columns.size(); i++) {
            columns.get(i).setSortOrder(-(i + 1));
        }
        columnRepository.saveAllAndFlush(columns);

        for (int i = 0; i < requestedIds.size(); i++) {
            byId.get(requestedIds.get(i)).setSortOrder(i);
        }
        columnRepository.saveAllAndFlush(columns);

        return toBoardDto(board);
    }

    @Transactional
    public BoardDto setArchived(Long actorId, Long boardId, boolean archived) {
        BoardEntity board = findBoardWithAccess(actorId, boardId, Role.PROJECT_MANAGER);
        board.setArchived(archived);
        BoardEntity saved = boardRepository.saveAndFlush(board);

        activityLogService.record(
                board.getProject().getWorkspace().getOrganization().getId(),
                board.getProject().getId(),
                null,
                findUserOrThrow(actorId),
                archived ? "BOARD_ARCHIVED" : "BOARD_RESTORED",
                "BOARD",
                saved.getId(),
                Map.of("archived", archived)
        );
        return toBoardDto(saved);
    }

    @Transactional
    public BoardDto duplicateBoard(Long actorId, Long boardId, DuplicateBoardRequest request) {
        BoardEntity source = findBoardWithAccess(actorId, boardId, Role.PROJECT_MANAGER);
        BoardEntity copy = new BoardEntity();
        copy.setProject(source.getProject());
        copy.setWorkflow(source.getWorkflow());
        copy.setName(request.name().trim());
        copy.setTemplate(false);
        BoardEntity savedCopy = boardRepository.save(copy);

        List<BoardColumnEntity> sourceCols = columnRepository.findAllByBoardIdOrderBySortOrderAsc(boardId);
        for (BoardColumnEntity src : sourceCols) {
            BoardColumnEntity colCopy = new BoardColumnEntity();
            colCopy.setBoard(savedCopy);
            colCopy.setStatus(src.getStatus());
            colCopy.setName(src.getName());
            colCopy.setSortOrder(src.getSortOrder());
            colCopy.setWipLimit(src.getWipLimit());
            columnRepository.save(colCopy);
        }

        activityLogService.record(
                source.getProject().getWorkspace().getOrganization().getId(),
                source.getProject().getId(),
                null,
                findUserOrThrow(actorId),
                "BOARD_DUPLICATED",
                "BOARD",
                savedCopy.getId(),
                Map.of("sourceBoardId", source.getId(), "name", savedCopy.getName())
        );
        return toBoardDto(savedCopy);
    }

    private WorkflowEntity resolveWorkflowForProject(ProjectEntity project, Long workflowId) {
        if (workflowId == null) {
            return workflowService.getOrCreateDefaultWorkflow(project);
        }
        WorkflowEntity wf = workflowRepository.findById(workflowId)
                .orElseThrow(() -> new ResourceNotFoundException("Workflow not found"));
        if (wf.getProject() != null && !wf.getProject().getId().equals(project.getId())) {
            throw new IllegalArgumentException("Workflow does not belong to this project");
        }
        return wf;
    }

    private BoardEntity findBoardWithAccess(Long userId, Long boardId, Role requiredRole) {
        BoardEntity board = boardRepository.findById(boardId)
                .orElseThrow(() -> new ResourceNotFoundException("Board not found"));
        permissionEvaluator.requireProjectRole(userId, board.getProject().getId(), requiredRole);
        return board;
    }

    private BoardDto toBoardDto(BoardEntity board) {
        List<BoardColumnEntity> columns = columnRepository.findAllByBoardIdOrderBySortOrderAsc(board.getId());
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : taskRepository.countActiveByBoardGroupedByColumn(board.getId())) {
            counts.put((Long) row[0], (Long) row[1]);
        }
        return WorkflowMapper.toBoardDto(board, columns, counts);
    }

    private UserEntity findUserOrThrow(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));
    }
}
