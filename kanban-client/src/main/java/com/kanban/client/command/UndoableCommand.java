package com.kanban.client.command;

/**
 * Reversible command executed by {@link CommandManager} for desktop Undo/Redo support.
 */
public interface UndoableCommand {

    String description();

    void execute();

    void undo();
}
