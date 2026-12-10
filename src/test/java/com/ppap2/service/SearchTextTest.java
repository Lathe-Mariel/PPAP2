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

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.ppap2.adapter.TextRectangleExtractor.Glyph;

import javafx.geometry.Rectangle2D;

/**
 * 検索用テキスト（行・段をまたぐ語の連結）を検証する。
 */
class SearchTextTest {

    @Test
    void joinsWordSplitAcrossLinesAndTrimsEdgeWhitespace() {
        List<Glyph> glyphs = new ArrayList<>();
        // 表示空間はY下向き。上の行（Yが小さい）→下の行の順に並ぶ
        addLine(glyphs, 100, 100, "ソフト ");
        addLine(glyphs, 100, 114, "ウェア");
        SearchText text = SearchText.of(glyphs);
        assertEquals("ソフトウェア", text.compact(),
                "行末の空白と改行を取り除いて語を連結する");
    }

    @Test
    void hitBoundsAreSplitByLine() {
        List<Glyph> glyphs = new ArrayList<>();
        addLine(glyphs, 100, 100, "ソフト");
        addLine(glyphs, 100, 114, "ウェア");
        SearchText text = SearchText.of(glyphs);
        var bounds = text.boundsByLine(0, text.compact().length());
        assertEquals(2, bounds.size(), "行ごとに矩形を返す");
        assertEquals(100 - 8, bounds.get(0).getMinY(), 1e-6);
        assertEquals(114 - 8, bounds.get(1).getMinY(), 1e-6);
        assertEquals(30, bounds.get(0).getWidth(), 1e-6, "1行目はソフトの幅だけ");
        assertEquals(30, bounds.get(1).getWidth(), 1e-6, "2行目はウェアの幅だけ");
    }

    @Test
    void keepsWhitespaceInsideLine() {
        List<Glyph> glyphs = new ArrayList<>();
        addLine(glyphs, 100, 700, "ソフト ウェア");
        SearchText text = SearchText.of(glyphs);
        assertEquals("ソフト ウェア", text.compact(),
                "行内の空白はそのまま残す");
    }

    /** 1行分の文字矩形を追加する（1文字10pt幅）。 */
    private static void addLine(List<Glyph> glyphs, double x, double baselineY,
            String line) {
        double cx = x;
        for (int i = 0; i < line.length(); i++) {
            glyphs.add(new Glyph(String.valueOf(line.charAt(i)),
                    new Rectangle2D(cx, baselineY - 8, 10, 10),
                    "Test", 10f, (float) baselineY));
            cx += 10;
        }
    }
}
