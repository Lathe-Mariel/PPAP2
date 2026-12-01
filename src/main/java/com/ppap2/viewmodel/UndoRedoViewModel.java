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
