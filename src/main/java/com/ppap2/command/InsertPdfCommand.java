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

import com.ppap2.adapter.PdfAnnotationReader;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.multipdf.PDFMergerUtility;
import org.apache.pdfbox.pdmodel.PDDocument;

/**
 * 他PDF挿入（仕様21: PDF結合・他PDF挿入）。1コマンド = 1 Undo。
 *
 * <p>他文書のページは PDFMergerUtility.appendDocument でオブジェクトグラフごと
 * 深複製する（リソースのクロスドキュメント共有を避ける）。undo は挿入ページを
 * 除去するだけ（複製済みオブジェクトは文書内に残るため、redo で再挿入できる）。</p>
 */
public final class InsertPdfCommand implements PageEditCommand {

    private final PdfDocument doc;
    private final Path sourceFile;
    /** 挿入先（0始まり。現在のページ位置基準）。 */
    private final int insertAt;
    private final String description;
    private List<PdfPage> inserted;
    private List<Integer> insertedPositions;

    /**
     * @param insertAt    挿入先インデックス（末尾に結合する場合はページ数と同じ値）
     * @param description Undo 表示用の説明（「PDF結合」「他PDF挿入」）
     */
    public InsertPdfCommand(PdfDocument doc, Path sourceFile, int insertAt,
            String description) {
        this.doc = doc;
        this.sourceFile = sourceFile;
        this.insertAt = insertAt;
        this.description = description;
    }

    @Override
    public void execute() {
        doc.getLock().writeLock().lock();
        try {
            if (inserted == null) {
                int oldCount = doc.getPageCount();
                try (PDDocument source = Loader.loadPDF(sourceFile.toFile())) {
                    new PDFMergerUtility().appendDocument(doc.getPdDocument(), source);
                } catch (java.io.IOException e) {
                    throw new UncheckedIOException(e);
                }
                List<PdfPage> added = doc.adoptUnwrappedPages();
                try {
                    new PdfAnnotationReader().readPages(added);
                } catch (java.io.IOException e) {
                    throw new UncheckedIOException(e);
                }
                // まず末尾に登録してツリーと一致させ、その後で挿入位置へ移動する
                for (PdfPage page : added) {
                    doc.registerPage(doc.getPageCount(), page);
                }
                if (insertAt < oldCount) {
                    doc.moveTrailingPages(Math.min(insertAt, oldCount), added.size());
                }
                inserted = added;
                insertedPositions = new ArrayList<>();
                for (int i = 0; i < added.size(); i++) {
                    insertedPositions.add(doc.indexOfPage(added.get(i)));
                }
            } else {
                // redo: 元の位置へ昇順に再挿入する
                for (int k = 0; k < inserted.size(); k++) {
                    int position = Math.min(insertedPositions.get(k), doc.getPageCount());
                    doc.insertPage(position, inserted.get(k));
                }
            }
        } finally {
            doc.getLock().writeLock().unlock();
        }
    }

    @Override
    public void undo() {
        doc.getLock().writeLock().lock();
        try {
            if (inserted == null) {
                return;
            }
            // 降順に除去する
            for (int k = inserted.size() - 1; k >= 0; k--) {
                doc.removePage(doc.indexOfPage(inserted.get(k)));
            }
        } finally {
            doc.getLock().writeLock().unlock();
        }
    }

    @Override
    public String getDescription() {
        return description;
    }
}
