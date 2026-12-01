/*
 * SPDX-License-Identifier: Apache-2.0
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.ppap2.command;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Consumer;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

/**
 * Undo/Redo履歴を管理する（View→ViewModel→UndoManager→Command→Model）。
 * 履歴は最大 {@value #MAX_HISTORY} 操作。新規コマンド実行でRedo履歴は破棄される。
 */
public final class UndoManager {

    public static final int MAX_HISTORY = 100;

    private final Deque<UndoableCommand> undoStack = new ArrayDeque<>();
    private final Deque<UndoableCommand> redoStack = new ArrayDeque<>();

    private final BooleanProperty canUndo = new SimpleBooleanProperty(false);
    private final BooleanProperty canRedo = new SimpleBooleanProperty(false);
    private final StringProperty undoDescription = new SimpleStringProperty("");
    private final StringProperty redoDescription = new SimpleStringProperty("");

    /** コマンド実行後に呼ばれるリスナ（未保存マーク・ページ構造変更の反映用）。 */
    private Consumer<UndoableCommand> afterCommandListener;

    public void execute(UndoableCommand command) {
        command.execute();
        undoStack.push(command);
        if (undoStack.size() > MAX_HISTORY) {
            // 最も古い履歴を破棄
            java.util.Iterator<UndoableCommand> it = undoStack.descendingIterator();
            it.next();
            it.remove();
        }
        redoStack.clear();
        updateState();
        notifyAfterCommand(command);
    }

    /**
     * 既に適用済みの操作（ドラッグ移動等、実行中にモデルを直接変更した場合）を
     * 履歴へ登録する。execute は呼ばない（二重適用防止）。
     */
    public void addExecuted(UndoableCommand command) {
        undoStack.push(command);
        if (undoStack.size() > MAX_HISTORY) {
            // 最も古い履歴を破棄
            java.util.Iterator<UndoableCommand> it = undoStack.descendingIterator();
            it.next();
            it.remove();
        }
        redoStack.clear();
        updateState();
        notifyAfterCommand(command);
    }

    public void undo() {
        if (undoStack.isEmpty()) {
            return;
        }
        UndoableCommand command = undoStack.pop();
        command.undo();
        redoStack.push(command);
        updateState();
        notifyAfterCommand(command);
    }

    public void redo() {
        if (redoStack.isEmpty()) {
            return;
        }
        UndoableCommand command = redoStack.pop();
        command.execute();
        undoStack.push(command);
        updateState();
        notifyAfterCommand(command);
    }

    public void clear() {
        undoStack.clear();
        redoStack.clear();
        updateState();
    }

    private void updateState() {
        canUndo.set(!undoStack.isEmpty());
        canRedo.set(!redoStack.isEmpty());
        undoDescription.set(undoStack.isEmpty() ? "" : undoStack.peek().getDescription());
        redoDescription.set(redoStack.isEmpty() ? "" : redoStack.peek().getDescription());
    }

    private void notifyAfterCommand(UndoableCommand command) {
        if (afterCommandListener != null) {
            afterCommandListener.accept(command);
        }
    }

    public void setAfterCommandListener(Consumer<UndoableCommand> listener) {
        this.afterCommandListener = listener;
    }

    public BooleanProperty canUndoProperty() {
        return canUndo;
    }

    public BooleanProperty canRedoProperty() {
        return canRedo;
    }

    public StringProperty undoDescriptionProperty() {
        return undoDescription;
    }

    public StringProperty redoDescriptionProperty() {
        return redoDescription;
    }
}
