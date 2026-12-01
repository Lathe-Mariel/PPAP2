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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

/**
 * UndoManager の履歴管理（仕様24: 履歴100操作・Redoは新規実行で破棄）。
 */
class UndoManagerTest {

    /** 実行・undo の効果をカウントするテスト用コマンド。 */
    private record CountingCommand(AtomicInteger counter, int delta, String description)
            implements UndoableCommand {

        @Override
        public void execute() {
            counter.addAndGet(delta);
        }

        @Override
        public void undo() {
            counter.addAndGet(-delta);
        }

        @Override
        public String getDescription() {
            return description;
        }
    }

    @Test
    void executeUndoRedoRoundTrip() {
        UndoManager manager = new UndoManager();
        AtomicInteger counter = new AtomicInteger();

        assertFalse(manager.canUndoProperty().get());
        assertFalse(manager.canRedoProperty().get());

        manager.execute(new CountingCommand(counter, 5, "A"));
        manager.execute(new CountingCommand(counter, 3, "B"));
        assertEquals(8, counter.get());
        assertTrue(manager.canUndoProperty().get());
        assertFalse(manager.canRedoProperty().get());

        manager.undo();
        assertEquals(5, counter.get());
        manager.undo();
        assertEquals(0, counter.get());
        assertFalse(manager.canUndoProperty().get());
        assertTrue(manager.canRedoProperty().get());

        manager.redo();
        assertEquals(5, counter.get());
        manager.redo();
        assertEquals(8, counter.get());
        assertFalse(manager.canRedoProperty().get());

        assertEquals("B", manager.undoDescriptionProperty().get());
        manager.undo();
        assertEquals("A", manager.undoDescriptionProperty().get());
        manager.undo();
        assertFalse(manager.canUndoProperty().get());
        assertEquals("A", manager.redoDescriptionProperty().get(),
                "Redo履歴の先頭は最後にundoした操作");
    }

    @Test
    void newCommandClearsRedoHistory() {
        UndoManager manager = new UndoManager();
        AtomicInteger counter = new AtomicInteger();

        manager.execute(new CountingCommand(counter, 1, "1"));
        manager.undo();
        assertEquals(0, counter.get());
        assertTrue(manager.canRedoProperty().get());

        manager.execute(new CountingCommand(counter, 10, "2"));
        assertFalse(manager.canRedoProperty().get(), "新規コマンド実行でRedo履歴は破棄される");
        assertEquals(10, counter.get());

        manager.undo();
        assertEquals(0, counter.get());
        manager.redo();
        assertEquals(10, counter.get());
    }

    @Test
    void historyIsCappedAtMaxOperations() {
        UndoManager manager = new UndoManager();
        AtomicInteger counter = new AtomicInteger();

        for (int i = 0; i < UndoManager.MAX_HISTORY + 5; i++) {
            manager.execute(new CountingCommand(counter, 1, "op" + i));
        }
        assertEquals(UndoManager.MAX_HISTORY + 5, counter.get());

        // 上限の100操作分はundoできる
        for (int i = 0; i < UndoManager.MAX_HISTORY; i++) {
            assertTrue(manager.canUndoProperty().get());
            manager.undo();
        }
        // 最も古い5操作は履歴から破棄されている
        assertEquals(5, counter.get());
        assertFalse(manager.canUndoProperty().get());

        manager.undo();
        assertEquals(5, counter.get(), "履歴切れのundoは状態を変えない");
    }

    @Test
    void addExecutedRegistersWithoutReapplying() {
        UndoManager manager = new UndoManager();
        AtomicInteger counter = new AtomicInteger();

        // ドラッグ移動のライブ変更（ViewModel.translateDirect 相当）を先に適用しておく
        counter.addAndGet(7);
        manager.addExecuted(new CountingCommand(counter, 7, "移動"));
        assertEquals(7, counter.get(), "addExecuted は execute を呼び直さない");

        manager.undo();
        assertEquals(0, counter.get());
        manager.redo();
        assertEquals(7, counter.get(), "redo は再度適用する");
    }

    @Test
    void afterCommandListenerNotifiedOnEveryOperation() {
        UndoManager manager = new UndoManager();
        AtomicInteger counter = new AtomicInteger();
        AtomicInteger notified = new AtomicInteger();
        java.util.List<String> seen = new java.util.ArrayList<>();
        manager.setAfterCommandListener(c -> {
            notified.incrementAndGet();
            seen.add(c.getDescription());
        });

        manager.execute(new CountingCommand(counter, 1, "1"));
        assertEquals(1, notified.get());
        manager.undo();
        assertEquals(2, notified.get());
        manager.redo();
        assertEquals(3, notified.get());
        manager.clear();
        // clear はリスナを呼ばない（文書入れ替え時のみ使用）

        manager.execute(new CountingCommand(counter, 1, "2"));
        assertEquals(4, notified.get());
        // リスナには実行されたコマンドが渡る（ページ構造変更の検出用）
        assertEquals(java.util.List.of("1", "1", "1", "2"), seen);
    }
}
