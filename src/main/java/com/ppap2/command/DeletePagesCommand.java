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
import java.util.Comparator;
import java.util.List;

import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;

/**
 * ページ削除（仕様21: 削除）。1コマンド = 1 Undo。
 *
 * <p>削除したページのラッパー（annotation を含む）を保持し、
 * undo で元の位置へ昇順に復元する。</p>
 */
public final class DeletePagesCommand implements PageEditCommand {

    private final PdfDocument doc;
    /** 昇順ソート済み。 */
    private final List<Integer> pageIndices;
    /** [元インデックス, 削除したページ] の組（execute 時に降順で構築）。 */
    private final List<Removed> removed = new ArrayList<>();

    private record Removed(int originalIndex, PdfPage page) {
    }

    /**
     * @param pageIndices 0始まりのページインデックス（重複・順不同可）
     */
    public DeletePagesCommand(PdfDocument doc, List<Integer> pageIndices) {
        this.doc = doc;
        this.pageIndices = new ArrayList<>(pageIndices);
        this.pageIndices.sort(Comparator.naturalOrder());
    }

    @Override
    public void execute() {
        removed.clear();
        // 降順に除去する（先頭側のインデックスがずれないように）
        for (int i = pageIndices.size() - 1; i >= 0; i--) {
            int index = Math.min(pageIndices.get(i), doc.getPageCount() - 1);
            removed.add(new Removed(index, doc.removePage(index)));
        }
    }

    @Override
    public void undo() {
        // removed は元インデックス降順で格納 → 逆順（昇順）に元の位置へ戻す
        for (int i = removed.size() - 1; i >= 0; i--) {
            Removed r = removed.get(i);
            doc.insertPage(Math.min(r.originalIndex(), doc.getPageCount()), r.page());
        }
    }

    @Override
    public String getDescription() {
        return pageIndices.size() == 1 ? "ページ削除" : "ページ削除（" + pageIndices.size() + "ページ）";
    }
}
