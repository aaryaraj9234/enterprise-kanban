package com.kanban.client.command;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

/**
 * Bounded Command-pattern Undo/Redo manager for reversible user actions.
 */
public class CommandManager {

    private final int maxHistory;
    private final Deque<UndoableCommand> undoStack = new ArrayDeque<>();
    private final Deque<UndoableCommand> redoStack = new ArrayDeque<>();

    public CommandManager() {
        this(50);
    }

    public CommandManager(int maxHistory) {
        if (maxHistory < 1) {
            throw new IllegalArgumentException("maxHistory must be at least 1");
        }
        this.maxHistory = maxHistory;
    }

    public void execute(UndoableCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        command.execute();
        undoStack.push(command);
        while (undoStack.size() > maxHistory) {
            undoStack.removeLast();
        }
        redoStack.clear();
    }

    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    public boolean canRedo() {
        return !redoStack.isEmpty();
    }

    public String undo() {
        if (undoStack.isEmpty()) {
            return null;
        }
        UndoableCommand cmd = undoStack.pop();
        cmd.undo();
        redoStack.push(cmd);
        return cmd.description();
    }

    public String redo() {
        if (redoStack.isEmpty()) {
            return null;
        }
        UndoableCommand cmd = redoStack.pop();
        cmd.execute();
        undoStack.push(cmd);
        return cmd.description();
    }

    public void clear() {
        undoStack.clear();
        redoStack.clear();
    }
}
