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

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

import com.ppap2.adapter.TextRectangleExtractor.Glyph;
import com.ppap2.model.SearchHit;

/**
 * 検索対象リストに表示する前後の文脈文字列を組み立てる（改修）。
 *
 * <p>{@link TextLineLayout} が求めた段（カラム）番号を使い、一致箇所の前後
 * {@link SearchHit#CONTEXT_CHARS} 文字を<strong>同じ段の中から</strong>取得する。
 * 2段組のPDFで隣の段の文字が混ざらないようにする。</p>
 *
 * <p>行情報は文字ごとの段番号の取得にだけ使い、文字の収集は文字抽出順
 * （表示空間の読み順）に沿って行う。これにより上付き文字のように
 * 行の高さが通常の文字と揃わない文字でも文脈が途切れない。</p>
 *
 * <p>行をまたぐ箇所には区切りとして空白を入れる。</p>
 */
final class TextContext {

    /** 一致箇所の前後の文脈。 */
    record Context(String before, String after) {
    }

    /** 文字（同一インスタンス）→ 段番号。 */
    private final IdentityHashMap<Glyph, Integer> columnByGlyph = new IdentityHashMap<>();

    /** 段を考慮した行から、文字ごとの段番号を準備する。 */
    TextContext(List<TextLineLayout.Line> lines) {
        if (lines == null) {
            return;
        }
        for (TextLineLayout.Line line : lines) {
            for (Glyph glyph : line.glyphs()) {
                columnByGlyph.put(glyph, line.column());
            }
        }
    }

    /**
     * 一致区間 [hitFrom, hitTo) の前後10文字を、同じ段の文字から取得する。
     */
    Context around(List<Glyph> glyphs, int hitFrom, int hitTo) {
        int from = clamp(hitFrom, 0, glyphs.size());
        int to = clamp(Math.max(from, hitTo), from, glyphs.size());
        if (glyphs.isEmpty() || from >= glyphs.size()) {
            return new Context("", "");
        }
        Glyph first = glyphs.get(from);
        Glyph last = glyphs.get(Math.max(from, to - 1));
        int beforeColumn = column(first);
        int afterColumn = column(last);
        return new Context(beforeText(glyphs, from, beforeColumn),
                afterText(glyphs, to, afterColumn, last));
    }

    // ------------------------------------------------------------------ before

    /** 一致開始文字より前の、同じ段の文字列（最大 CONTEXT_CHARS 文字）。 */
    private String beforeText(List<Glyph> glyphs, int from, int column) {
        int limit = SearchHit.CONTEXT_CHARS;
        List<Glyph> collected = new ArrayList<>();
        // 抽出順を遡り、同じ段の文字だけを集める
        for (int i = from - 1; i >= 0 && collected.size() < limit; i--) {
            Glyph glyph = glyphs.get(i);
            if (!sameColumn(glyph, column)) {
                continue;
            }
            collected.add(0, glyph);
        }
        return of(collected);
    }

    // ------------------------------------------------------------------- after

    /** 一致終了文字より後の、同じ段の文字列（最大 CONTEXT_CHARS 文字）。 */
    private String afterText(List<Glyph> glyphs, int from, int column, Glyph last) {
        int limit = SearchHit.CONTEXT_CHARS;
        List<Glyph> collected = new ArrayList<>();
        for (int i = from; i < glyphs.size() && collected.size() < limit; i++) {
            Glyph glyph = glyphs.get(i);
            if (!sameColumn(glyph, column)) {
                continue;
            }
            collected.add(glyph);
        }
        String text = of(collected);
        // 一致語が行末で終わり次の行から続く場合は区切りの空白を入れる
        if (!collected.isEmpty() && isLineBreak(last, collected.get(0))) {
            text = " " + text;
        }
        return text;
    }

    // ---------------------------------------------------------------- helpers

    /** 文字の段番号（不明なら 0）。 */
    private int column(Glyph glyph) {
        Integer column = columnByGlyph.get(glyph);
        return column == null ? 0 : column;
    }

    /** 文字が指定の段に属するか（段番号が不明な文字は除外しない）。 */
    private boolean sameColumn(Glyph glyph, int column) {
        Integer actual = columnByGlyph.get(glyph);
        return actual == null || actual == column;
    }

    /** 文字を連結する（行をまたぐ箇所に空白を挿入）。 */
    private static String of(List<Glyph> glyphs) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < glyphs.size(); i++) {
            if (i > 0 && isLineBreak(glyphs.get(i - 1), glyphs.get(i))) {
                text.append(' ');
            }
            text.append(glyphs.get(i).text());
        }
        return text.toString();
    }

    /** 前行からの折り返し（ベースラインが大きく変わる／行頭へ戻る）か。 */
    private static boolean isLineBreak(Glyph previous, Glyph current) {
        double maxSize = Math.max(previous.fontSizePt(), current.fontSizePt());
        if (maxSize <= 0) {
            maxSize = 10;
        }
        return Math.abs(current.baselineY() - previous.baselineY()) > maxSize * 0.75
                || current.bounds().getMinX() < previous.bounds().getMinX();
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
