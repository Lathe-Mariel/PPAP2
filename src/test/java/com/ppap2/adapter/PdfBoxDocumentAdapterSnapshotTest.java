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

package com.ppap2.adapter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.model.PdfDocument;
import com.ppap2.testutil.TestPdfGenerator;

/**
 * AI校正へ渡す参照用コピー（{@link PdfBoxDocumentAdapter#saveSnapshot}）のテスト（改修）。
 *
 * <p>未保存のページ編集がコピーに反映され、読み込み元のファイルは
 * 変更されないことを検証する。</p>
 */
class PdfBoxDocumentAdapterSnapshotTest {

    @TempDir
    Path tempDir;

    @Test
    void snapshotReflectsUnsavedPageRemovalWithoutChangingSource() throws IOException {
        Path source = TestPdfGenerator.generateTextPdf(tempDir.resolve("source.pdf"), 3);
        Path snapshot = tempDir.resolve("snapshot.pdf");
        PdfBoxDocumentAdapter adapter = new PdfBoxDocumentAdapter();

        try (PdfDocument doc = adapter.load(source)) {
            doc.removePage(0);
            assertEquals(2, doc.getPageCount());
            adapter.saveSnapshot(doc, snapshot);
        }

        // 読み込み元のファイルは編集前のまま
        try (PDDocument original = Loader.loadPDF(source.toFile())) {
            assertEquals(3, original.getNumberOfPages());
        }
        // コピーは現在のページ構成（3ページから1ページ目を削除）を反映する
        try (PDDocument copied = Loader.loadPDF(snapshot.toFile())) {
            assertEquals(2, copied.getNumberOfPages());
            String text = new PDFTextStripper().getText(copied);
            assertTrue(text.startsWith("Page 2"),
                    "削除後の先頭ページは元の2ページ目: " + text);
        }
    }
}
