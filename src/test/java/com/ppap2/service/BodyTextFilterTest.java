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
 * 本文選択の対象となる文字（本文だけ）の判定（改修）を検証する。
 */
class BodyTextFilterTest {

    @Test
    void keepsBodyAndExcludesMarginalia() {
        List<Glyph> glyphs = new ArrayList<>();
        List<Glyph> header = addLine(glyphs, 50, 20, "ランニングヘッダー", 9, 0);
        List<Glyph> title = addLine(glyphs, 50, 70, "記事タイトル", 24, 0);
        List<Glyph> subtitle = addLine(glyphs, 50, 100, "サブタイトル", 16, 0);
        List<Glyph> body = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            body.addAll(addLine(glyphs, 50, 160 + i * 14,
                    "本文の文字列がここに並びます", 9, 0));
        }
        List<Glyph> caption = addLine(glyphs, 50, 620, "図1 部品の構成", 7, 0);
        List<Glyph> captionSameSize = addLine(glyphs, 50, 645, "図2 部品の構成", 9, 0);
        List<Glyph> footnote = addLine(glyphs, 50, 675, "注：これは小さな注記です", 8, 0);
        List<Glyph> pageNumber = addLine(glyphs, 50, 740, "12", 9, 0);
        List<Glyph> footer = addLine(glyphs, 50, 780, "2027年1月号 奥付", 6, 0);

        List<Glyph> selected = BodyTextFilter.bodyGlyphs(glyphs);

        assertTrue(selected.containsAll(body), "本文は残す");
        assertTrue(header.stream().noneMatch(selected::contains), "ランニングヘッダーは除く");
        assertTrue(title.stream().noneMatch(selected::contains), "タイトル類は除く");
        assertTrue(subtitle.stream().noneMatch(selected::contains));
        assertTrue(caption.stream().noneMatch(selected::contains), "小さいキャプションは除く");
        assertTrue(captionSameSize.stream().noneMatch(selected::contains),
                "本文と同じサイズの短いキャプションも除く");
        assertTrue(footnote.stream().noneMatch(selected::contains), "小さい注記は除く");
        assertTrue(pageNumber.stream().noneMatch(selected::contains), "ノンブルは除く");
        assertTrue(footer.stream().noneMatch(selected::contains), "フッターは除く");
    }

    @Test
    void keepsSectionHeadingInsideBodyRun() {
        List<Glyph> glyphs = new ArrayList<>();
        List<Glyph> heading = addLine(glyphs, 50, 100, "第1節 見出し", 11, 0);
        List<Glyph> body = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            body.addAll(addLine(glyphs, 50, 121 + i * 14,
                    "本文の文字列がここに並びます", 8, 0));
        }

        List<Glyph> selected = BodyTextFilter.bodyGlyphs(glyphs);

        assertTrue(selected.containsAll(heading), "本文に続く見出しは本文として残す");
        assertTrue(selected.containsAll(body));
    }

    @Test
    void keepsBodySentenceStartingWithFigureReference() {
        List<Glyph> glyphs = new ArrayList<>();
        List<Glyph> body = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            body.addAll(addLine(glyphs, 50, 100 + i * 14,
                    "本文の文字列がここに並びます", 9, 0));
        }
        List<Glyph> reference = addLine(glyphs, 50, 390,
                "図1に示すように本文を選択する．", 9, 0);

        List<Glyph> selected = BodyTextFilter.bodyGlyphs(glyphs);

        assertTrue(selected.containsAll(reference),
                "図番号で始まる本文の文はキャプション扱いしない");
    }

    @Test
    void excludesNarrowSideColumn() {
        List<Glyph> glyphs = new ArrayList<>();
        List<Glyph> leftBody = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            leftBody.addAll(addLine(glyphs, 50, 100 + i * 14,
                    "本文の文字列がここに並びます", 9, 0));
        }
        List<Glyph> sidebar = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            sidebar.addAll(addLine(glyphs, 260, 100 + i * 14,
                    "コラムの文章", 9, 0));
        }
        List<Glyph> rightBody = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            rightBody.addAll(addLine(glyphs, 400, 100 + i * 14,
                    "本文の文字列がここに並びます", 9, 0));
        }

        List<Glyph> selected = BodyTextFilter.bodyGlyphs(glyphs);

        assertTrue(selected.containsAll(leftBody), "本文の左段は残す");
        assertTrue(selected.containsAll(rightBody), "本文の右段は残す");
        assertFalse(sidebar.stream().anyMatch(selected::contains),
                "文字数の少ないコラム段は本文に含めない");
    }

    /** 1行分の文字矩形を追加し、その行の文字を返す（1文字10pt幅）。 */
    private static List<Glyph> addLine(List<Glyph> glyphs, double x, double baseline,
            String line, double fontSize, int column) {
        List<Glyph> added = new ArrayList<>();
        double cx = x + column * 300;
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
