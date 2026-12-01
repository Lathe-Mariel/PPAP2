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

package com.ppap2.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.adapter.PdfBoxDocumentAdapter;
import com.ppap2.adapter.TextRectangleExtractor;
import com.ppap2.adapter.TextRectangleExtractor.Glyph;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.SearchHit;
import com.ppap2.testutil.TestPdfGenerator;

/**
 * 特殊リンタ（改修: クーリエ・上付き）の検証。
 */
class SpecialLintServiceTest {

    @TempDir
    Path tempDir;

    private final TextRectangleExtractor extractor = new TextRectangleExtractor();
    private final SpecialLintService service = new SpecialLintService(extractor);

    private PdfDocument load() throws IOException {
        Path pdf = TestPdfGenerator.generateSpecialLintPdf(
                tempDir.resolve("special-lint.pdf"));
        return new PdfBoxDocumentAdapter().load(pdf);
    }

    @Test
    void glyphCarriesFontMetadata() throws IOException {
        try (PdfDocument doc = load()) {
            List<Glyph> glyphs = extractor.getGlyphs(doc.getPage(0));
            assertTrue(glyphs.stream().anyMatch(g -> g.fontName() != null
                            && g.fontName().toLowerCase().contains("courier")),
                    "Courier フォント名が Glyph に保持されること");
            assertTrue(glyphs.stream().anyMatch(g -> g.fontSizePt() > 0
                            && g.baselineY() > 0),
                    "フォントサイズ・ベースラインが Glyph に保持されること");
        }
    }

    @Test
    void courierTextIsHighlighted() throws IOException {
        try (PdfDocument doc = load()) {
            List<SearchHit> hits = service.lintCourier(doc);
            assertEquals(1, hits.size(), () -> "hits=" + describe(hits));
            assertEquals("Courier", hits.get(0).getMatchedText(),
                    "Courier フォントの文字列だけがヒットすること");
            assertEquals(SpecialLintService.COURIER_COLOR,
                    hits.get(0).getHighlightColor());
            assertNull(hits.get(0).getLinterWord(),
                    "特殊リンタはワードではなく固定色でハイライトする");
            assertEquals("Normal ", hits.get(0).getContextBefore(),
                    "一致語の前の文脈が取得できること");
            assertEquals(" text E=mc2", hits.get(0).getContextAfter(),
                    "行をまたぐ箇所には区切り空白が入ること");
        }
    }

    @Test
    void superscriptIsHighlighted() throws IOException {
        try (PdfDocument doc = load()) {
            List<SearchHit> hits = service.lintSuperscript(doc);
            assertEquals(1, hits.size(), () -> "hits=" + describe(hits));
            assertEquals("2", hits.get(0).getMatchedText(),
                    "上付きの '2' だけがヒットすること");
            assertEquals(SpecialLintService.SUPERSCRIPT_COLOR,
                    hits.get(0).getHighlightColor());
            assertTrue(hits.get(0).getContextBefore().endsWith("E=mc"),
                    "上付き文字の前の文脈: " + hits.get(0).getContextBefore());
            assertEquals(" small", hits.get(0).getContextAfter(),
                    "下の行の文字は区切り空白付きで続くこと");
        }
    }

    @Test
    void headingLineAboveBodyIsNotSuperscript() throws IOException {
        Path pdf = TestPdfGenerator.generateHeadingOverBodyPdf(
                tempDir.resolve("heading-over-body.pdf"));
        try (PdfDocument doc = new PdfBoxDocumentAdapter().load(pdf)) {
            List<SearchHit> hits = service.lintSuperscript(doc);
            assertTrue(hits.isEmpty(),
                    "見出し行を上付きと誤判定しないこと: " + describe(hits));
        }
    }

    @Test
    void figureTablePatternMatchesTwoDigitLabels() {
        String text = "図12 表03 写真45 リスト99 図123 図1 図１３";
        List<String> matches = SpecialLintService.findFigureTableRanges(text).stream()
                .map(range -> text.substring(range[0], range[1]))
                .toList();
        assertEquals(List.of("図12", "表03", "写真45", "リスト99", "図1", "図１３"), matches,
                "図N・表N・写真N・リストN（1〜2桁）だけを検出する");
    }

    private static String describe(List<SearchHit> hits) {
        StringBuilder sb = new StringBuilder();
        for (SearchHit hit : hits) {
            sb.append('[').append(hit.getMatchedText()).append(']');
        }
        return sb.toString();
    }
}
