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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.ppap2.adapter.TextRectangleExtractor.Glyph;

import javafx.geometry.Rectangle2D;

/**
 * {@link TextLineLayout} の段（カラム）考慮行分割。
 */
class TextLineLayoutTest {

    /**
     * 左段 x=50..249、右段 x=300..499 の2段組を模した文字群。
     * PDFBox のソート結果に合わせて行優先（左右交互）で並べる。
     */
    private static List<Glyph> twoColumnGlyphs(int rows) {
        List<Glyph> glyphs = new ArrayList<>();
        for (int row = 0; row < rows; row++) {
            double y = 100 + row * 14;
            for (int i = 0; i < 20; i++) {
                glyphs.add(glyph("L" + row + "_" + i, 50 + i * 10, y));
            }
            for (int i = 0; i < 20; i++) {
                glyphs.add(glyph("R" + row + "_" + i, 300 + i * 10, y));
            }
        }
        return glyphs;
    }

    private static Glyph glyph(String text, double x, double y) {
        return new Glyph(text, new Rectangle2D(x, y, 9, 10));
    }

    @Test
    void twoColumnsAreSplitAndOrderedLeftThenRight() {
        List<TextLineLayout.Line> lines = TextLineLayout.lines(twoColumnGlyphs(8));

        assertEquals(16, lines.size(), "2段 × 8行");
        // 左段を上から下、次に右段を上から下の読み順
        for (int row = 0; row < 8; row++) {
            TextLineLayout.Line left = lines.get(row);
            assertTrue(left.bounds().getMaxX() < 290, "先頭8行は左段");
            assertEquals("L" + row + "_0", left.glyphs().getFirst().text(), "左段は上から順");
            assertEquals(20, left.glyphs().size(), "左段の行の文字数");
        }
        for (int row = 0; row < 8; row++) {
            TextLineLayout.Line right = lines.get(8 + row);
            assertTrue(right.bounds().getMinX() >= 300, "後半8行は右段");
            assertEquals("R" + row + "_0", right.glyphs().getFirst().text(), "右段は上から順");
        }
    }

    @Test
    void singleColumnKeepsOneLinePerRow() {
        List<Glyph> glyphs = new ArrayList<>();
        for (int row = 0; row < 8; row++) {
            double y = 100 + row * 14;
            for (int i = 0; i < 20; i++) {
                glyphs.add(glyph("A" + row + "_" + i, 50 + i * 10, y));
            }
        }
        List<TextLineLayout.Line> lines = TextLineLayout.lines(glyphs);

        assertEquals(8, lines.size(), "単段は行ごとに1つ");
        for (int row = 0; row < 8; row++) {
            assertEquals("A" + row + "_0", lines.get(row).glyphs().getFirst().text());
        }
    }

    @Test
    void spanningLineIsNotSplitAtGutter() {
        List<Glyph> glyphs = twoColumnGlyphs(8);
        // 段をまたぐ見出し行（左端から右端まで隙間なく続く）
        for (int i = 0; i < 45; i++) {
            glyphs.add(glyph("H", 50 + i * 10, 60));
        }
        List<TextLineLayout.Line> lines = TextLineLayout.lines(glyphs);

        assertEquals(17, lines.size(), "見出し1行 + 2段 × 8行");
        TextLineLayout.Line heading = lines.getFirst();
        assertEquals("H", heading.glyphs().getFirst().text());
        assertTrue(heading.bounds().getMaxX() > 490, "段をまたぐ見出しは分割しない");
        assertEquals(45, heading.glyphs().size());
    }

    @Test
    void shortSecondColumnIsStillSeparated() {
        List<Glyph> glyphs = new ArrayList<>();
        for (int row = 0; row < 12; row++) {
            double y = 100 + row * 14;
            for (int i = 0; i < 20; i++) {
                glyphs.add(glyph("L" + row + "_" + i, 50 + i * 10, y));
            }
            // 右段は最初の3行だけ（記事末尾など）
            if (row < 3) {
                for (int i = 0; i < 20; i++) {
                    glyphs.add(glyph("R" + row + "_" + i, 300 + i * 10, y));
                }
            }
        }

        List<TextLineLayout.Line> lines = TextLineLayout.lines(glyphs);

        assertEquals(15, lines.size(), "左段12行 + 右段3行");
        for (int row = 0; row < 12; row++) {
            assertTrue(lines.get(row).bounds().getMaxX() < 290, "先頭は左段");
        }
        for (int row = 0; row < 3; row++) {
            assertTrue(lines.get(12 + row).bounds().getMinX() >= 300, "後半は右段");
        }
    }

    @Test
    void lineContainingFindsLineByIdentity() {
        List<Glyph> glyphs = twoColumnGlyphs(4);
        List<TextLineLayout.Line> lines = TextLineLayout.lines(glyphs);
        Glyph target = lines.get(5).glyphs().get(2);

        TextLineLayout.Line found = TextLineLayout.lineContaining(lines, target);

        assertNotNull(found);
        assertEquals(lines.get(5), found);
    }

    @Test
    void emptyGlyphsYieldNoLines() {
        assertTrue(TextLineLayout.lines(List.of()).isEmpty());
        assertTrue(TextLineLayout.lines(null).isEmpty());
    }
}
