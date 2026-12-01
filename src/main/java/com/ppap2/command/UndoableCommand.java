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

/**
 * Undo可能な操作を表すコマンド（Command Pattern）。
 * ViewModel は UndoManager.execute() 経由でのみ Model を変更する。
 */
public interface UndoableCommand {

    /** 操作を実行する。 */
    void execute();

    /** 操作を取り消す。 */
    void undo();

    /** 操作の説明（Undo/Redo UI表示用）。 */
    String getDescription();
}
