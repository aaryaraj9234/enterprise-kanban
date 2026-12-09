package com.kanban.client.command;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandManagerTest {

    @Test
    void undoAndRedoMaintainBoundedHistoryAndClearRedoOnNewCommand() {
        CommandManager manager = new CommandManager(2);
        AtomicInteger value = new AtomicInteger(0);

        manager.execute(incrementCommand(value, 1));
        manager.execute(incrementCommand(value, 2));
        manager.execute(incrementCommand(value, 3));

        assertEquals(6, value.get());
        assertTrue(manager.canUndo());

        assertEquals("add-3", manager.undo());
        assertEquals(3, value.get());
        assertTrue(manager.canRedo());

        assertEquals("add-2", manager.undo());
        assertEquals(1, value.get());
        // Bounded history size = 2 means the oldest add-1 was evicted
        assertFalse(manager.canUndo());

        assertEquals("add-2", manager.redo());
        assertEquals(3, value.get());

        // Executing a new command clears redo stack
        manager.execute(incrementCommand(value, 10));
        assertFalse(manager.canRedo());
        assertEquals(13, value.get());
    }

    private UndoableCommand incrementCommand(AtomicInteger target, int delta) {
        return new UndoableCommand() {
            @Override
            public String description() {
                return "add-" + delta;
            }

            @Override
            public void execute() {
                target.addAndGet(delta);
            }

            @Override
            public void undo() {
                target.addAndGet(-delta);
            }
        };
    }
}
