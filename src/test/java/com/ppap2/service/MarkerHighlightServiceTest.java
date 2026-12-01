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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ppap2.adapter.PdfBoxDocumentAdapter;
import com.ppap2.adapter.TextRectangleExtractor;
import com.ppap2.adapter.TextRectangleExtractor.Glyph;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;

/**
 * マーカー型ハイライト（Acrobat相当）の行矩形群計算。
 */
class MarkerHighlightServiceTest {

    @TempDir
    Path tempDir;

    private PdfDocument doc;
    private PdfPage page;
    private List<Glyph> glyphs;

    @BeforeEach
    void setUp() throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("marker.pdf"), 1);
        doc = new PdfBoxDocumentAdapter().load(pdf);
        page = doc.getPage(0);
        glyphs = new TextRectangleExtractor().getGlyphs(page);
    }

    @AfterEach
    void tearDown() throws IOException {
        doc.close();
    }

    private static Point2D center(Glyph g) {
        return new Point2D(g.getCenterX(), g.getCenterY());
    }

    /** 指定文字（1文字）のグリフを順方向に探す。 */
    private int indexOf(String text, int from) {
        for (int i = from; i < glyphs.size(); i++) {
            if (glyphs.get(i).text().equals(text)) {
                return i;
            }
        }
        throw new AssertionError("グリフが見つからない: " + text);
    }

    @Test
    void sameLineDragYieldsSingleTrimmedQuad() {
        int q = indexOf("q", 0);   // "quick" の q
        int f = indexOf("f", 0);   // "fox" の f（同じ行の後方）
        List<Rectangle2D> quads = MarkerHighlightService.computeQuads(
                glyphs, center(glyphs.get(q)), center(glyphs.get(f)));
        assertEquals(1, quads.size(), "同一行 = 1つの行矩形");
        Rectangle2D quad = quads.get(0);
        // 矩形は quick の先頭〜 fox の末尾の文字を含む（左右はトリミングされる）
        assertTrue(quad.getMinX() <= glyphs.get(q).bounds().getMinX(),
                "始点文字を含む");
        assertTrue(quad.getMaxX() >= glyphs.get(f).bounds().getMaxX(),
                "終点文字を含む");
        assertTrue(quad.getMaxX() < glyphs.get(indexOf(".", 0)).bounds().getMaxX(),
                "行末までは広がらない");
    }

    @Test
    void multiLineDragYieldsPerLineQuads() {
        int z = indexOf("z", 0);   // 1行目 "lazy" の z
        int l = indexOf("l", z);  // 2行目 "linter" の l
        List<Rectangle2D> quads = MarkerHighlightService.computeQuads(
                glyphs, center(glyphs.get(z)), center(glyphs.get(l)));
        assertEquals(2, quads.size(), "2行 = 2つの行矩形");
        assertTrue(quads.get(0).getMaxY() <= quads.get(1).getMinY() + 1,
                "行矩形は上から順に並ぶ");
    }

    @Test
    void upwardDragTrimsInReadingOrder() {
        // 2行目の途中 → 1行目の途中（逆方向）
        int w = indexOf("w", indexOf("L", 0));   // 2行目 "linter" の w
        int h = indexOf("h", 0);   // "here." の h（1行目末尾）
        List<Rectangle2D> quads = MarkerHighlightService.computeQuads(
                glyphs, center(glyphs.get(w)), center(glyphs.get(h)));
        assertEquals(2, quads.size());
        // 始点行（2行目）は始点 X から左側、終点行（1行目）は終点 X から右側
        // （矩形群は常に上の行から順に返る）
        Rectangle2D endLine = quads.get(0);
        Rectangle2D startLine = quads.get(1);
        assertTrue(startLine.getMaxX() <= glyphs.get(w).bounds().getMaxX() + 0.5,
                "始点行は始点の左側のみ");
        assertTrue(endLine.getMinX() >= glyphs.get(h).bounds().getMinX() - 0.5,
                "終点行は終点の右側のみ");
    }

    @Test
    void dragOnBlankAreaFarFromTextYieldsNoQuads() {
        // どのテキスト行からも離れた余白（A4右下）
        List<Rectangle2D> quads = MarkerHighlightService.computeQuads(
                glyphs, new Point2D(400, 600), new Point2D(450, 650));
        assertTrue(quads.isEmpty(), "テキストから離れたドラッグはフォールバック（矩形）へ");
    }

    @Test
    void dragNearButNotExactlyOnLineSnaps() {
        // 行1の少し上（行の高さ×2.5以内）から始めてもスナップする
        Glyph q = glyphs.get(indexOf("q", 0));
        Point2D start = new Point2D(q.getCenterX(), q.bounds().getMinY() - 10);
        Point2D end = new Point2D(q.getCenterX() + 50, q.getCenterY());
        List<Rectangle2D> quads = MarkerHighlightService.computeQuads(
                glyphs, start, end);
        assertEquals(1, quads.size(), "近くの行にスナップしてハイライトされる");
    }

    @Test
    void noGlyphsYieldsNoQuads() {
        List<Rectangle2D> quads = MarkerHighlightService.computeQuads(
                List.of(), new Point2D(10, 10), new Point2D(50, 50));
        assertTrue(quads.isEmpty(), "テキストなしページはフォールバック（矩形）へ");
    }

    /** 左段 x=50..249、右段 x=300..499 の2段組を模した文字群。 */
    private static List<Glyph> twoColumnGlyphs(int rows) {
        List<Glyph> glyphs = new java.util.ArrayList<>();
        for (int row = 0; row < rows; row++) {
            double y = 100 + row * 14;
            for (int i = 0; i < 20; i++) {
                glyphs.add(new Glyph("L", new Rectangle2D(50 + i * 10, y, 9, 10)));
            }
            for (int i = 0; i < 20; i++) {
                glyphs.add(new Glyph("R", new Rectangle2D(300 + i * 10, y, 9, 10)));
            }
        }
        return glyphs;
    }

    @Test
    void twoColumnDragSelectsOnlyOneColumn() {
        List<Glyph> twoCol = twoColumnGlyphs(8);
        // 左段の2行目 → 4行目（行の両端を超えた位置から）
        Point2D start = new Point2D(45, 114);
        Point2D end = new Point2D(260, 142);

        List<Glyph> selected = MarkerHighlightService.selectGlyphs(twoCol, start, end);
        assertEquals(60, selected.size(), "左段の3行 × 20文字");
        assertTrue(selected.stream().allMatch(g -> g.bounds().getMaxX() < 290),
                "右段の文字を含まない");

        List<Rectangle2D> quads = MarkerHighlightService.computeQuads(twoCol, start, end);
        assertEquals(3, quads.size(), "3行分の矩形");
        assertTrue(quads.stream().allMatch(q -> q.getMaxX() < 300),
                "矩形も左段に収まる");
    }
}
