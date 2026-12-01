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

package com.ppap2.viewmodel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import com.ppap2.model.PdfSelection;
import com.ppap2.service.TextLineLayout;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.geometry.Point2D;

/**
 * 2段組PDFの Text Select（改修: 各段に合わせて行選択する）。
 */
class TextSelectionColumnTest {

    @TempDir
    Path tempDir;

    private PdfDocument doc;
    private PdfPage page;
    private TextSelectionViewModel vm;
    private List<Glyph> glyphs;
    private List<TextLineLayout.Line> lines;

    @BeforeEach
    void setUp() throws IOException {
        Path pdf = TestPdfGenerator.generateTwoColumnTextPdf(
                tempDir.resolve("twocolumn.pdf"), 10);
        doc = new PdfBoxDocumentAdapter().load(pdf);
        page = doc.getPage(0);
        TextRectangleExtractor extractor = new TextRectangleExtractor();
        vm = new TextSelectionViewModel(extractor);
        glyphs = extractor.getGlyphs(page);
        lines = TextLineLayout.lines(glyphs);
    }

    @AfterEach
    void tearDown() throws IOException {
        doc.close();
    }

    private static Point2D center(Glyph g) {
        return new Point2D(g.getCenterX(), g.getCenterY());
    }

    private static String textOf(List<Glyph> glyphs) {
        StringBuilder sb = new StringBuilder();
        for (Glyph g : glyphs) {
            sb.append(g.text());
        }
        return sb.toString();
    }

    @Test
    void linesAreSplitIntoColumnsInReadingOrder() {
        assertEquals(20, lines.size(), "10行 × 2段");
        for (int row = 0; row < 10; row++) {
            assertTrue(textOf(lines.get(row).glyphs()).startsWith("left line " + (row + 1)),
                    "左段を上から下: " + textOf(lines.get(row).glyphs()));
            assertTrue(lines.get(row).bounds().getMaxX() < 300, "左段の行");
        }
        for (int row = 0; row < 10; row++) {
            assertTrue(textOf(lines.get(10 + row).glyphs())
                            .startsWith("right line " + (row + 1)),
                    "右段を上から下: " + textOf(lines.get(10 + row).glyphs()));
            assertTrue(lines.get(10 + row).bounds().getMinX() >= 300, "右段の行");
        }
    }

    @Test
    void dragWithinLeftColumnDoesNotSelectRightColumn() {
        Glyph start = lines.get(1).glyphs().getFirst();   // left line 2
        Glyph end = lines.get(4).glyphs().getLast();      // left line 5

        vm.beginDrag(page, center(start));
        vm.dragTo(page, center(end));
        PdfSelection selection = vm.getSelection();

        assertTrue(selection.getText().contains("left line 2"), selection.getText());
        assertTrue(selection.getText().contains("left line 5"), selection.getText());
        assertFalse(selection.getText().contains("right"),
                "右段の文字を含まない: " + selection.getText());
        assertEquals(4, selection.getLineRects().size(), "4行分の行矩形");
    }

    @Test
    void dragWithinRightColumnDoesNotSelectLeftColumn() {
        Glyph start = lines.get(12).glyphs().getFirst();  // right line 3
        Glyph end = lines.get(14).glyphs().getLast();     // right line 5

        vm.beginDrag(page, center(start));
        vm.dragTo(page, center(end));
        PdfSelection selection = vm.getSelection();

        assertTrue(selection.getText().contains("right line 3"), selection.getText());
        assertFalse(selection.getText().contains("left"),
                "左段の文字を含まない: " + selection.getText());
        assertEquals(3, selection.getLineRects().size());
    }

    @Test
    void tripleClickSelectsOnlyOneColumnLine() {
        vm.selectLineAt(page, center(lines.get(2).glyphs().get(3)));  // left line 3
        PdfSelection selection = vm.getSelection();

        assertEquals("left line 3 alpha beta gamma", selection.getText());
        assertEquals(1, selection.getLineRects().size());
    }

    @Test
    void doubleClickSelectsWordWithinColumnLine() {
        List<Glyph> line = lines.get(2).glyphs();  // left line 3
        int alpha = -1;
        for (int i = 0; i < line.size(); i++) {
            if (line.get(i).text().equals("a")) {
                alpha = i;
                break;
            }
        }
        assertTrue(alpha >= 0, "alpha の文字を検出");

        vm.selectWordAt(page, center(line.get(alpha)));

        assertEquals("alpha", vm.getSelection().getText(),
                "単語選択が段・行をまたがない");
    }
}
