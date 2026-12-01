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
import java.util.List;
import java.util.Objects;

import com.ppap2.model.PdfAnnotationObject;

/**
 * annotation の移動。ドラッグ開始〜終了で1コマンド（1 Undo）。
 * 複数選択（グループ化された annotation を含む）を同時に移動できる。
 */
public final class MoveObjectCommand implements UndoableCommand {

    private final List<PdfAnnotationObject> targets;
    private final double dx;
    private final double dy;

    public MoveObjectCommand(List<PdfAnnotationObject> targets, double dx, double dy) {
        this.targets = new ArrayList<>(targets);
        this.dx = dx;
        this.dy = dy;
    }

    @Override
    public void execute() {
        for (PdfAnnotationObject target : targets) {
            target.translate(dx, dy);
        }
    }

    @Override
    public void undo() {
        for (PdfAnnotationObject target : targets) {
            target.translate(-dx, -dy);
        }
    }

    @Override
    public String getDescription() {
        return targets.size() == 1 ? "移動" : "移動（" + targets.size() + "オブジェクト）";
    }

    public List<PdfAnnotationObject> getTargets() {
        return Objects.requireNonNull(List.copyOf(targets));
    }
}
