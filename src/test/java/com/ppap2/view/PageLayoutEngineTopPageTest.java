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

package com.ppap2.view;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Path;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.adapter.PdfBoxDocumentAdapter;
import com.ppap2.model.PdfDocument;
import com.ppap2.viewmodel.PdfViewerViewModel.PageLayout;

import javafx.geometry.Rectangle2D;

/**
 * ページ先頭へのスクロール直後、直前ページの下端がビューポート上端と
 * わずかに重なっても、対象ページを最上位ページとして判定すること（改修）を検証する。
 */
class PageLayoutEngineTopPageTest {

    @TempDir
    Path tempDir;

    @Test
    void previousPageTouchingViewportTopIsIgnored() throws IOException {
        Path pdf = tempDir.resolve("varied.pdf");
        try (PDDocument pd = new PDDocument()) {
            pd.addPage(new PDPage(new PDRectangle(589.605f, 650)));
            pd.addPage(new PDPage(new PDRectangle(589.605f, 802.204f)));
            pd.addPage(new PDPage(new PDRectangle(589.605f, 500)));
            pd.save(pdf.toFile());
        }

        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
            PageLayoutEngine engine = new PageLayoutEngine(slot -> { });
            engine.setDocument(doc);
            engine.setMode(PageLayout.CONTINUOUS);
            engine.setZoom(1.1);

            double page2Top = engine.slotTopY(1);
            // 前ページの下端が可視領域の上端から 0.2pt だけ入り込む状態
            engine.updateVisibleRect(new Rectangle2D(0, page2Top - 0.2, 500, 300));

            assertEquals(1, engine.getTopVisiblePage(),
                    "直前ページの丸め誤差程度の重なりは無視し、対象ページを最上位とする");
        }
    }
}
