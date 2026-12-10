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
import java.util.List;

import com.ppap2.adapter.TextRectangleExtractor.Glyph;

import javafx.geometry.Rectangle2D;

/**
 * 検索・リンタ用の本文テキスト（改修: 行をまたぐ語の一致）。
 *
 * <p>文字矩形を {@link TextLineLayout} の読み順（段ごとに上から下）へ並べ直し、
 * 行内の文字を単純連結して検索用の文字列を作る。これにより次の2点を解決する。</p>
 *
 * <ul>
 *   <li>2段組PDFで、左段の折り返し語の続きが右段の文字を挟んでいた問題
 *       （行ごとの並び順ではなく段ごとの読み順にする）</li>
 *   <li>折り返し位置に空白文字が入っている PDF で語が分断される問題
 *       （各行の先頭・末尾の空白を取り除く）</li>
 * </ul>
 *
 * <p>改行文字は常に取り除く。検索文字列の各文字は元の文字矩形（Glyph）に
 * 対応付けられ、ヒットの矩形・前後文脈の算出に使う。</p>
 */
final class SearchText {

    /** 読み順に並べた文字矩形。 */
    private final List<Glyph> glyphs;
    /** 行をまたぐ語を連結した検索用文字列（改行・行端の空白なし）。 */
    private final String compact;
    /** compact の各文字 → {@link #glyphs} のインデックス。 */
    private final int[] glyphAt;
    /** compact の各文字 → 行番号（読み順・先頭が0）。 */
    private final int[] lineOf;

    private SearchText(List<Glyph> glyphs, String compact, int[] glyphAt,
            int[] lineOf) {
        this.glyphs = glyphs;
        this.compact = compact;
        this.glyphAt = glyphAt;
        this.lineOf = lineOf;
    }

    /**
     * 文字矩形から検索用テキストを作る。
     * 空の場合は空のテキストを返す。
     */
    static SearchText of(List<Glyph> source) {
        List<Glyph> ordered = new ArrayList<>();
        StringBuilder compact = new StringBuilder();
        List<Integer> glyphIndexes = new ArrayList<>();
        List<Integer> lineIndexes = new ArrayList<>();
        if (source != null && !source.isEmpty()) {
            int lineNumber = 0;
            for (TextLineLayout.Line line : TextLineLayout.lines(source)) {
                // 行内の文字をいったん集め、行端の空白だけを取り除く
                List<Character> chars = new ArrayList<>();
                List<Integer> charGlyphs = new ArrayList<>();
                for (Glyph glyph : line.glyphs()) {
                    int glyphIndex = ordered.size();
                    ordered.add(glyph);
                    String text = glyph.text();
                    if (text == null) {
                        continue;
                    }
                    for (int i = 0; i < text.length(); i++) {
                        char c = text.charAt(i);
                        if (TextMatcher.isNewline(c)) {
                            continue;
                        }
                        chars.add(c);
                        charGlyphs.add(glyphIndex);
                    }
                }
                int from = 0;
                int to = chars.size();
                while (from < to && Character.isWhitespace(chars.get(from))) {
                    from++;
                }
                while (to > from && Character.isWhitespace(chars.get(to - 1))) {
                    to--;
                }
                for (int i = from; i < to; i++) {
                    compact.append(chars.get(i));
                    glyphIndexes.add(charGlyphs.get(i));
                    lineIndexes.add(lineNumber);
                }
                lineNumber++;
            }
        }
        int[] glyphAt = new int[glyphIndexes.size()];
        int[] lineOf = new int[glyphIndexes.size()];
        for (int i = 0; i < glyphAt.length; i++) {
            glyphAt[i] = glyphIndexes.get(i);
            lineOf[i] = lineIndexes.get(i);
        }
        return new SearchText(List.copyOf(ordered), compact.toString(), glyphAt, lineOf);
    }

    /** 読み順に並べた文字矩形。 */
    List<Glyph> glyphs() {
        return glyphs;
    }

    /** 検索用文字列（改行・行端の空白なし）。 */
    String compact() {
        return compact;
    }

    /** compact の文字インデックスに対応する文字矩形のインデックス。 */
    int glyphIndexAt(int compactIndex) {
        return glyphAt[compactIndex];
    }

    /**
     * 一致区間 [compactFrom, compactTo) を表示行ごとに分割した矩形を返す（改修）。
     * 行をまたぐ一致でも、各行の実際の文字範囲だけがハイライトされる。
     */
    List<Rectangle2D> boundsByLine(int compactFrom, int compactTo) {
        List<Rectangle2D> bounds = new ArrayList<>();
        int i = compactFrom;
        while (i < compactTo) {
            int line = lineOf[i];
            int j = i + 1;
            while (j < compactTo && lineOf[j] == line) {
                j++;
            }
            bounds.add(union(glyphAt[i], glyphAt[j - 1] + 1));
            i = j;
        }
        return bounds;
    }

    /** 文字矩形インデックス [from, to) の外接矩形。 */
    private Rectangle2D union(int from, int to) {
        double minX = Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        for (int i = from; i < to; i++) {
            Rectangle2D b = glyphs.get(i).bounds();
            minX = Math.min(minX, b.getMinX());
            minY = Math.min(minY, b.getMinY());
            maxX = Math.max(maxX, b.getMaxX());
            maxY = Math.max(maxY, b.getMaxY());
        }
        return new Rectangle2D(minX, minY, maxX - minX, maxY - minY);
    }
}
