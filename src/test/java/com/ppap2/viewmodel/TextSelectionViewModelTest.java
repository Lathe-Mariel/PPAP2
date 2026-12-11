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
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.testutil.TestPdfGenerator;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;

/**
 * Text Select の4操作（仕様10: ドラッグ/ダブルクリック/トリプルクリック/Shift選択）。
 */
class TextSelectionViewModelTest {

    @TempDir
    Path tempDir;

    private PdfDocument doc;
    private PdfPage page;
    private TextSelectionViewModel vm;
    private List<Glyph> glyphs;

    @BeforeEach
    void setUp() throws IOException {
        Path pdf = TestPdfGenerator.generateTextPdf(tempDir.resolve("select.pdf"), 1);
        doc = new PdfBoxDocumentAdapter().load(pdf);
        page = doc.getPage(0);
        vm = new TextSelectionViewModel(new TextRectangleExtractor());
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

    private String textOf(int from, int toInclusive) {
        StringBuilder sb = new StringBuilder();
        for (int i = from; i <= toInclusive; i++) {
            sb.append(glyphs.get(i).text());
        }
        return sb.toString();
    }

    @Test
    void dragSelectsRangeOnOneLine() {
        int first = indexOf("T", 0);   // "The" の T
        int last = indexOf("z", 0);   // "lazy" の z（同じ行の後方）
        vm.beginDrag(page, center(glyphs.get(first)));
        vm.dragTo(page, center(glyphs.get(last)));
        PdfSelection sel = vm.getSelection();
        assertEquals(textOf(first, last), sel.getText(), "ドラッグ範囲の文字列");
        assertEquals(0, sel.getPageIndex());
        assertEquals(1, sel.getLineRects().size(), "同一行 = 1つの行矩形");
    }

    @Test
    void doubleClickSelectsWord() {
        int q = indexOf("q", 0);   // "quick" の q
        vm.selectWordAt(page, center(glyphs.get(q)));
        PdfSelection sel = vm.getSelection();
        assertEquals("quick", sel.getText(), "ダブルクリック = 単語選択");
    }

    @Test
    void tripleClickSelectsWholeLine() {
        int q = indexOf("q", 0);
        vm.selectLineAt(page, center(glyphs.get(q)));
        PdfSelection sel = vm.getSelection();
        // 行1（"The quick brown fox ..."）全体 = 同じY位置のグリフ群
        double lineY = glyphs.get(q).bounds().getMinY();
        StringBuilder expected = new StringBuilder();
        for (Glyph g : glyphs) {
            if (Math.abs(g.bounds().getMinY() - lineY) < 4) {
                expected.append(g.text());
            }
        }
        assertTrue(sel.getText().startsWith("The quick brown"),
                "トリプルクリック = 行選択: " + sel.getText());
        assertTrue(sel.getText().contains("here."),
                "行末まで選択される: " + sel.getText());
        assertEquals(expected.toString(), sel.getText());
        assertEquals(1, sel.getLineRects().size());
    }

    @Test
    void shiftClickExtendsFromAnchor() {
        int t = indexOf("T", 0);
        int f = indexOf("f", 0);   // "fox" の f
        vm.beginDrag(page, center(glyphs.get(t)));
        vm.extendTo(page, center(glyphs.get(f)));
        PdfSelection sel = vm.getSelection();
        assertEquals(textOf(t, f), sel.getText(), "Shift選択は基準点から現在位置まで");
    }

    @Test
    void dragOnBlankAreaYieldsEmptySelection() {
        vm.beginDrag(page, new Point2D(300, 400));
        vm.dragTo(page, new Point2D(400, 500));
        PdfSelection sel = vm.getSelection();
        assertTrue(sel.isEmpty(), "文字の無い場所の選択は空");
    }

    @Test
    void dragInLineGapStillSelectsText() {
        // 当たり判定拡大（改修）: 行間の隙域でドラッグしても最寄りの行にスナップする
        int t = indexOf("T", 0);   // 1行目
        int l = indexOf("L", 0);   // 2行目 "Line 2" の L
        int z = indexOf("z", 0);   // 1行目 "lazy" の z
        double gap = glyphs.get(l).bounds().getMinY()
                - glyphs.get(t).bounds().getMaxY();
        // 1行目の下端から行間の1/4下（文字の外・行間の内）を横になぞる
        double y = glyphs.get(t).bounds().getMaxY() + gap * 0.25;
        vm.beginDrag(page, new Point2D(glyphs.get(t).getCenterX(), y));
        vm.dragTo(page, new Point2D(glyphs.get(z).getCenterX(), y));
        PdfSelection sel = vm.getSelection();
        assertEquals(textOf(t, z), sel.getText(),
                "行間のドラッグは最寄り行（1行目）にスナップして選択する");
    }

    @Test
    void doubleClickSlightlyOffGlyphStillSelectsWord() {
        // 当たり判定拡大（改修）: 文字矩形の下端よりさらに下（高さの30%下）でも掴める
        int q = indexOf("q", 0);   // "quick" の q
        Rectangle2D b = glyphs.get(q).bounds();
        Point2D below = new Point2D(b.getMinX() + b.getWidth() / 2,
                b.getMaxY() + b.getHeight() * 0.3);
        vm.selectWordAt(page, below);
        assertEquals("quick", vm.getSelection().getText(),
                "文字の直ぐ下のクリックも単語選択になる");
    }

    @Test
    void dragFromTitleIntoBodySelectsOnlyBody() {
        int title = indexOf("P", 0);   // タイトル "Page 1"
        int body = indexOf("q", 0);    // 本文 "quick"
        vm.beginDrag(page, center(glyphs.get(title)));
        vm.dragTo(page, center(glyphs.get(body)));
        PdfSelection sel = vm.getSelection();
        assertFalse(sel.getText().contains("Page 1"),
                "本文を含む選択ではタイトルを選択対象にしない: " + sel.getText());
        assertTrue(sel.getText().contains("The q"),
                "本文は選択される: " + sel.getText());
    }

    @Test
    void tripleClickOnTitleStillSelectsTitle() {
        int title = indexOf("P", 0);   // タイトル "Page 1"
        vm.selectLineAt(page, center(glyphs.get(title)));
        assertEquals("Page 1", vm.getSelection().getText().strip(),
                "本文を含まないタイトルだけの選択は従来どおりできる");
    }

    @Test
    void clearRemovesSelection() {
        vm.selectWordAt(page, center(glyphs.get(indexOf("q", 0))));
        vm.clear();
        assertEquals(null, vm.selectionProperty().get(), "clear で選択解除");
    }

    @Test
    void memoBodyIsSelectableAsTextSelectTarget() {
        TextMemoAnnotation memo = new TextMemoAnnotation(
                new Rectangle2D(72, 600, 200, 40), "メモ本文です",
                javafx.scene.paint.Color.RED, TextMemoAnnotation.FONT_GOTHIC, 12);
        page.getAnnotations().add(memo);

        vm.selectMemo(page, memo);
        PdfSelection sel = vm.getSelection();
        assertEquals("メモ本文です", sel.getText(), "テキストメモ本文を選択対象にする（仕様10）");
        assertEquals(1, sel.getLineRects().size());
        // 選択矩形はメモの表示空間矩形（Y反転: user maxY=640 → display minY≈202）
        Rectangle2D display = sel.getLineRects().get(0);
        assertEquals(72, display.getMinX(), 0.01);
        assertEquals(202, display.getMinY(), 0.2);
        assertEquals(40, display.getHeight(), 0.01);
    }

    @Test
    void selectionCoversChosenGlyphBounds() {
        int t = indexOf("T", 0);
        int z = indexOf("z", 0);
        vm.beginDrag(page, center(glyphs.get(t)));
        vm.dragTo(page, center(glyphs.get(z)));
        Rectangle2D rect = vm.getSelection().getLineRects().get(0);
        Rectangle2D first = glyphs.get(t).bounds();
        Rectangle2D last = glyphs.get(z).bounds();
        double centerY = first.getMinY() + first.getHeight() / 2;
        assertTrue(rect.contains(first.getMinX(), centerY)
                        && rect.contains(last.getMaxX(), centerY),
                "行矩形は選択文字を包含する");
    }
}
