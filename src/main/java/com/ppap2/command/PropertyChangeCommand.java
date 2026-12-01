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

import java.util.Objects;

/**
 * annotation の属性変更（テキスト・色・フォント等）を1 Undo として扱うコマンド。
 * 「編集確定 = 1 Undo」（仕様24）。
 */
public final class PropertyChangeCommand implements UndoableCommand {

    private final String description;
    private final Runnable apply;
    private final Runnable revert;

    public PropertyChangeCommand(String description, Runnable apply, Runnable revert) {
        this.description = Objects.requireNonNull(description);
        this.apply = Objects.requireNonNull(apply);
        this.revert = Objects.requireNonNull(revert);
    }

    @Override
    public void execute() {
        apply.run();
    }

    @Override
    public void undo() {
        revert.run();
    }

    @Override
    public String getDescription() {
        return description;
    }
}
