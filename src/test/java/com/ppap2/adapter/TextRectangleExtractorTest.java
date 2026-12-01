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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.testutil.TestPdfGenerator;

class TextRectangleExtractorTest {

    @TempDir
    Path tempDir;

    @Test
    void textPageHasGlyphsInDisplaySpace() throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("text.pdf"), 2);
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
            PdfPage page = doc.getPage(0);
            List<TextRectangleExtractor.Glyph> glyphs = new TextRectangleExtractor().getGlyphs(page);
            assertFalse(glyphs.isEmpty(), "テキストページには文字が存在するはず");
            // 表示空間（Y下向き）: 行ごとに左から右へ、行は上から下へソートされていること
            for (int i = 1; i < glyphs.size(); i++) {
                TextRectangleExtractor.Glyph prev = glyphs.get(i - 1);
                TextRectangleExtractor.Glyph curr = glyphs.get(i);
                boolean sameLineRightOf = curr.bounds().getMinX() >= prev.bounds().getMinX() - 1e-6;
                boolean lowerLine = curr.bounds().getMinY() > prev.bounds().getMinY() - 1e-6;
                assertTrue(sameLineRightOf || lowerLine,
                        "文字は行内でX順、行間で上から下にソートされていること");
            }
            // 表示空間のYは上から下向き: 1行目「Page 1」が最も小さいYを持つこと
            assertEquals('P', glyphs.get(0).text().charAt(0), "最初の文字は最上位行の先頭");
            // ページ内に収まっていること
            double pageHeight = page.getHeight();
            double pageWidth = page.getWidth();
            for (TextRectangleExtractor.Glyph g : glyphs) {
                assertTrue(g.bounds().getMinY() >= -1 && g.bounds().getMaxY() <= pageHeight + 1,
                        "グリフ矩形はページ高さ内にあること");
                assertTrue(g.bounds().getMinX() >= -1 && g.bounds().getMaxX() <= pageWidth + 1,
                        "グリフ矩形はページ幅内にあること");
            }
        }
    }

    @Test
    void scanPageHasNoText() throws IOException {
        Path pdf = TestPdfGenerator.generateScanPdf(tempDir.resolve("scan.pdf"));
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
            TextRectangleExtractor extractor = new TextRectangleExtractor();
            PdfPage textPage = doc.getPage(0);
            PdfPage scanPage = doc.getPage(1);
            assertAll(
                    () -> assertTrue(extractor.hasText(textPage), "テキストページはテキストあり"),
                    () -> assertFalse(extractor.hasText(scanPage), "スキャンページはテキストなし"),
                    () -> assertTrue(extractor.getGlyphs(scanPage).isEmpty(),
                            "スキャンページの文字矩形は空"));
        }
    }

    @Test
    void glyphCacheReturnsSameInstance() throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("cache.pdf"), 1);
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
            TextRectangleExtractor extractor = new TextRectangleExtractor();
            PdfPage page = doc.getPage(0);
            List<TextRectangleExtractor.Glyph> first = extractor.getGlyphs(page);
            List<TextRectangleExtractor.Glyph> second = extractor.getGlyphs(page);
            assertNotNull(first);
            assertTrue(first == second, "同一ページの抽出結果はキャッシュされること");
        }
    }
}
