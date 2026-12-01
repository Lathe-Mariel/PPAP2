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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 複数のコマンドを1つのUndo単位にまとめるコンポジット。
 * undo は逆順に実行する。
 */
public final class CompositeCommand implements UndoableCommand {

    private final String description;
    private final List<UndoableCommand> commands;

    public CompositeCommand(String description, List<UndoableCommand> commands) {
        this.description = description;
        this.commands = new ArrayList<>(commands);
    }

    @Override
    public void execute() {
        for (UndoableCommand c : commands) {
            c.execute();
        }
    }

    @Override
    public void undo() {
        List<UndoableCommand> reversed = new ArrayList<>(commands);
        Collections.reverse(reversed);
        for (UndoableCommand c : reversed) {
            c.undo();
        }
    }

    @Override
    public String getDescription() {
        return description;
    }

    /** 構成するコマンド（作業一覧の削除追跡用・改修）。 */
    public List<UndoableCommand> getCommands() {
        return List.copyOf(commands);
    }
}
