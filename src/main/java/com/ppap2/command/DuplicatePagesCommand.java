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

import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;

import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDPage;

/**
 * ページ複製（仕様21: 複製）。1コマンド = 1 Undo。
 *
 * <p>同一文書内の複製には importPage の浅いコピーを使う（リソース共有は同文書内なら安全）。
 * 複製ページの /Annots は元ページと配列を共有するため除去し、
 * 内容物のみの複製とする。複製は各対象ページの直後に挿入する。</p>
 */
public final class DuplicatePagesCommand implements PageEditCommand {

    private final PdfDocument doc;
    /** 昇順ソート済み・範囲内のみの対象インデックス。 */
    private final List<Integer> pageIndices;
    private final List<PDPage> duplicates = new ArrayList<>();
    private final List<PdfPage> wrappers = new ArrayList<>();

    public DuplicatePagesCommand(PdfDocument doc, List<Integer> pageIndices) {
        this.doc = doc;
        List<Integer> valid = new ArrayList<>();
        for (int index : pageIndices) {
            if (index >= 0 && index < doc.getPageCount()) {
                valid.add(index);
            }
        }
        valid.sort(Comparator.naturalOrder());
        this.pageIndices = valid;
    }

    @Override
    public void execute() {
        doc.getLock().writeLock().lock();
        try {
            if (duplicates.isEmpty()) {
                createDuplicates();
            }
            boolean firstTime = wrappers.isEmpty();
            int shift = 0;
            for (int k = 0; k < duplicates.size(); k++) {
                int position = pageIndices.get(k) + 1 + shift;
                shift++;
                PdfPage wrapper = firstTime ? doc.adoptPage(duplicates.get(k))
                        : wrappers.get(k);
                if (firstTime) {
                    wrappers.add(wrapper);
                }
                doc.insertPage(position, wrapper);
            }
        } finally {
            doc.getLock().writeLock().unlock();
        }
    }

    private void createDuplicates() {
        try {
            for (int index : pageIndices) {
                PDPage source = doc.getPage(index).getPdPage();
                PDPage dup = doc.getPdDocument().importPage(source);
                // 元ページと /Annots 配列を共有しない（annotation は複製しない）
                dup.getCOSObject().removeItem(COSName.ANNOTS);
                // importPage は末尾へ追加するため、一旦ツリーから外す
                int last = doc.getPdDocument().getPages().getCount() - 1;
                doc.getPdDocument().getPages().remove(last);
                duplicates.add(dup);
            }
        } catch (java.io.IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void undo() {
        doc.getLock().writeLock().lock();
        try {
            // 降順に除去する（dup k の位置は pageIndices.get(k) + 1 + k）
            for (int k = wrappers.size() - 1; k >= 0; k--) {
                doc.removePage(pageIndices.get(k) + 1 + k);
            }
        } finally {
            doc.getLock().writeLock().unlock();
        }
    }

    @Override
    public String getDescription() {
        return pageIndices.size() == 1 ? "ページ複製" : "ページ複製（" + pageIndices.size() + "ページ）";
    }
}
