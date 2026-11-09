package com.ppap2.viewmodel;

import com.ppap2.command.UndoManager;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.StringProperty;

/**
 * Undo/Redo のUI状態と操作（編集メニュー・Ctrl+Z / Ctrl+Y 用）。
 */
public final class UndoRedoViewModel {

    private final UndoManager undoManager;

    public UndoRedoViewModel(UndoManager undoManager) {
        this.undoManager = undoManager;
    }

    public void undo() {
        undoManager.undo();
    }

    public void redo() {
        undoManager.redo();
    }

    public BooleanProperty canUndoProperty() {
        return undoManager.canUndoProperty();
    }

    public BooleanProperty canRedoProperty() {
        return undoManager.canRedoProperty();
    }

    public StringProperty undoDescriptionProperty() {
        return undoManager.undoDescriptionProperty();
    }

    public StringProperty redoDescriptionProperty() {
        return undoManager.redoDescriptionProperty();
    }
}
