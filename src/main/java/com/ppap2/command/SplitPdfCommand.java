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
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.ppap2.adapter.PdfAnnotationWriter;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;

import org.apache.pdfbox.multipdf.PDFMergerUtility;
import org.apache.pdfbox.pdmodel.PDDocument;

/**
 * PDF分割（仕様21: 分割）。1コマンド = 1 Undo。
 *
 * <p>指定範囲のページを新しいPDFファイルへ書き出し、現在の文書からは除去する。
 * 出力ファイルには現在の annotation も反映される（保存時と同じ適用処理を行う）。
 * undo は現在の文書から除去したページを復元する（出力ファイルは残る）。</p>
 */
public final class SplitPdfCommand implements PageEditCommand {

    private final PdfDocument doc;
    private final int from;
    private final int to;
    private final Path targetFile;
    private final List<PdfPage> removed = new ArrayList<>();

    /**
     * @param from 対象範囲の先頭（0始まり）
     * @param to   対象範囲の末尾（0始まり・inclusive）
     */
    public SplitPdfCommand(PdfDocument doc, int from, int to, Path targetFile) {
        this.doc = doc;
        this.from = from;
        this.to = to;
        this.targetFile = targetFile;
    }

    @Override
    public void execute() {
        doc.getLock().writeLock().lock();
        try {
            // annotation を PDDocument へ反映（分割ファイルにも含める）
            new PdfAnnotationWriter(doc.getPdDocument()).apply(doc);
            writeSplitFile();
            removed.clear();
            for (int i = to; i >= from; i--) {
                removed.add(doc.removePage(i));
            }
        } catch (java.io.IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            doc.getLock().writeLock().unlock();
        }
    }

    private void writeSplitFile() throws java.io.IOException {
        try (PDDocument split = new PDDocument()) {
            new PDFMergerUtility().appendDocument(split, doc.getPdDocument());
            // 範囲外のページを除去する（降順）
            int total = split.getPages().getCount();
            for (int i = total - 1; i >= 0; i--) {
                if (i < from || i > to) {
                    split.getPages().remove(i);
                }
            }
            split.save(targetFile.toFile());
        }
    }

    @Override
    public void undo() {
        doc.getLock().writeLock().lock();
        try {
            // removed は降順（to..from）で格納 → 逆順に走査して元の位置へ戻す
            for (int i = removed.size() - 1; i >= 0; i--) {
                PdfPage page = removed.get(i);
                // removed.get(i) は元インデックス to - i のページ
                doc.insertPage(Math.min(to - i, doc.getPageCount()), page);
            }
        } finally {
            doc.getLock().writeLock().unlock();
        }
    }

    @Override
    public String getDescription() {
        return "PDF分割（" + (from + 1) + "〜" + (to + 1) + "ページ）";
    }
}
