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

import com.ppap2.model.PdfDocument;

/**
 * ページ回転（仕様21: 回転）。1コマンド = 1 Undo。
 *
 * <p>回転はページの並び順を変えないため、インデックスは実行間で安定する。
 * undo は元の回転角度を復元する。</p>
 */
public final class RotatePagesCommand implements PageEditCommand {

    private final PdfDocument doc;
    private final List<Integer> pageIndices;
    /** 追加する回転角（90 / -90 / 180）。 */
    private final int deltaDegrees;
    /** [ページ, 元の回転角]。初回 execute 時に記録し、undo/redo で使い回す。 */
    private final List<Rotation> saved = new ArrayList<>();

    private record Rotation(int pageIndex, int originalRotation) {
    }

    public RotatePagesCommand(PdfDocument doc, List<Integer> pageIndices, int deltaDegrees) {
        this.doc = doc;
        this.pageIndices = List.copyOf(pageIndices);
        this.deltaDegrees = deltaDegrees;
    }

    @Override
    public void execute() {
        if (saved.isEmpty()) {
            for (int index : pageIndices) {
                if (index < 0 || index >= doc.getPageCount()) {
                    continue;
                }
                int original = doc.getPage(index).getRotation();
                saved.add(new Rotation(index, original));
                doc.getPage(index).getPdPage().setRotation(
                        Math.floorMod(original + deltaDegrees, 360));
            }
        } else {
            for (Rotation r : saved) {
                doc.getPage(r.pageIndex()).getPdPage().setRotation(
                        Math.floorMod(r.originalRotation() + deltaDegrees, 360));
            }
        }
    }

    @Override
    public void undo() {
        for (int i = saved.size() - 1; i >= 0; i--) {
            Rotation r = saved.get(i);
            doc.getPage(r.pageIndex()).getPdPage().setRotation(r.originalRotation());
        }
    }

    @Override
    public String getDescription() {
        return pageIndices.size() == 1 ? "ページ回転" : "ページ回転（" + pageIndices.size() + "ページ）";
    }
}
