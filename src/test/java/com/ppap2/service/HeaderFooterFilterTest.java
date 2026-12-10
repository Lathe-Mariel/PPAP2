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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.ppap2.adapter.TextRectangleExtractor.Glyph;

import javafx.geometry.Rectangle2D;

/**
 * 本文選択からノンブル・フッター・ヘッダーを除外する判定（改修）を検証する。
 */
class HeaderFooterFilterTest {

    private static final double PAGE_HEIGHT = 800;

    @Test
    void excludesHeaderPageNumberAndFooter() {
        List<Glyph> glyphs = new ArrayList<>();
        List<Glyph> header = addLine(glyphs, 50, 20, "ランニングヘッダー", 9);
        List<Glyph> title = addLine(glyphs, 50, 70, "記事タイトル", 24);
        List<Glyph> subtitle = addLine(glyphs, 50, 100, "サブタイトル", 16);
        List<Glyph> body = addLine(glyphs, 50, 160, "本文の文字列がここに並びます", 9);
        for (int i = 0; i < 29; i++) {
            body.addAll(addLine(glyphs, 50, 174 + i * 14,
                    "本文の文字列がここに並びます", 9));
        }
        List<Glyph> footnote = addLine(glyphs, 50, 650, "注：これは脚注です", 8);
        List<Glyph> pageNumber = addLine(glyphs, 50, 740, "12", 9);
        List<Glyph> footer = addLine(glyphs, 50, 780, "2027年1月号 奥付", 6);

        List<Glyph> selected = HeaderFooterFilter.bodyGlyphs(glyphs, PAGE_HEIGHT);

        assertTrue(selected.containsAll(body), "本文は残す");
        assertTrue(selected.containsAll(title), "記事タイトルは本文選択の対象に残す");
        assertTrue(selected.containsAll(subtitle));
        assertTrue(selected.containsAll(footnote), "脚注は本文選択の対象に残す");
        assertTrue(header.stream().noneMatch(selected::contains), "ヘッダーは除外する");
        assertTrue(pageNumber.stream().noneMatch(selected::contains), "ノンブルは除外する");
        assertTrue(footer.stream().noneMatch(selected::contains), "フッターは除外する");
    }

    @Test
    void keepsLargeTextBlockNearBottom() {
        List<Glyph> glyphs = new ArrayList<>();
        List<Glyph> body = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            body.addAll(addLine(glyphs, 50, 100 + i * 14,
                    "本文の文字列がここに並びます", 9));
        }
        // 下端近くまで続く本文ブロック（文字数が多い）はフッター扱いしない
        List<Glyph> lower = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            lower.addAll(addLine(glyphs, 50, 560 + i * 14, "章の続きの本文です", 9));
        }
        List<Glyph> selected = HeaderFooterFilter.bodyGlyphs(glyphs, PAGE_HEIGHT);
        assertTrue(selected.containsAll(body));
        assertTrue(selected.containsAll(lower));
    }

    @Test
    void noGapKeepsEverything() {
        List<Glyph> glyphs = new ArrayList<>();
        List<Glyph> body = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            body.addAll(addLine(glyphs, 50, 100 + i * 14, "本文", 9));
        }
        assertTrue(HeaderFooterFilter.bodyGlyphs(glyphs, PAGE_HEIGHT)
                .containsAll(body));
    }

    /** 1行分の文字矩形を追加し、その行の文字を返す（1文字10pt幅）。 */
    private static List<Glyph> addLine(List<Glyph> glyphs, double x, double baseline,
            String line, double fontSize) {
        List<Glyph> added = new ArrayList<>();
        double cx = x;
        for (int i = 0; i < line.length(); i++) {
            Glyph glyph = new Glyph(String.valueOf(line.charAt(i)),
                    new Rectangle2D(cx, baseline - fontSize * 0.85, 10, fontSize),
                    "Test", (float) fontSize, (float) baseline);
            glyphs.add(glyph);
            added.add(glyph);
            cx += 10;
        }
        return added;
    }
}
