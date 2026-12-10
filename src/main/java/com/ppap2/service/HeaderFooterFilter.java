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
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import com.ppap2.adapter.TextRectangleExtractor.Glyph;

import javafx.geometry.Rectangle2D;

/**
 * 本文選択からノンブル・フッター・ヘッダーを除外する（改修）。
 *
 * <p>文字矩形を視覚行にまとめ、行間の大きな切れ目でブロックに分割する。
 * 最も文字数の多いブロックを本文とみなし、その前後でページ上端・下端に
 * あるブロック（ノンブル・フッター・ランニングヘッダー）を選択対象から外す。
 * 記事タイトル・図表キャプション・脚注など、本文前後でもページ端に無い
 * ブロックは除外しない。</p>
 */
public final class HeaderFooterFilter {

    /** 上端ヘッダーとみなすブロックの下端（ページ高さ比）。 */
    private static final double HEADER_BAND_RATIO = 0.06;
    /** 下端フッターとみなすブロックの下端（ページ高さ比）。 */
    private static final double FOOTER_BAND_RATIO = 0.90;
    /** ブロックの切れ目とみなす行間（通常行間に対する倍率）。 */
    private static final double BLOCK_GAP_RATIO = 1.5;
    /** 行間の切れ目とみなす最小値（pt）。 */
    private static final double BLOCK_GAP_MIN = 4;

    private HeaderFooterFilter() {
    }

    /**
     * 本文選択の対象になる文字矩形（ヘッダー・フッターを除く）。
     *
     * @param glyphs     ページの全文字矩形（表示空間）
     * @param pageHeight ページの表示高さ（pt）
     */
    public static List<Glyph> bodyGlyphs(List<Glyph> glyphs, double pageHeight) {
        if (glyphs == null || glyphs.isEmpty() || pageHeight <= 0) {
            return glyphs == null ? List.of() : glyphs;
        }
        List<Row> rows = rows(glyphs);
        if (rows.size() < 2) {
            return glyphs;
        }
        List<Block> blocks = blocks(rows);
        if (blocks.size() < 2) {
            return glyphs;
        }
        Block main = mainBlock(blocks);
        // 下端の小さいブロック（ノンブル・フッター）だけを除外する。下端にあっても
        // 文字数の多い本文ブロック（章の途中など）は除外しない。
        int smallBlockGlyphs = Math.max(16, main.glyphs().size() / 20);
        Set<Glyph> excluded = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Block block : blocks) {
            if (block == main) {
                continue;
            }
            boolean header = block.maxY() < pageHeight * HEADER_BAND_RATIO;
            boolean footer = block.maxY() > pageHeight * FOOTER_BAND_RATIO
                    && block.glyphs().size() <= smallBlockGlyphs;
            if (header || footer) {
                excluded.addAll(block.glyphs());
            }
        }
        if (excluded.isEmpty()) {
            return glyphs;
        }
        List<Glyph> body = new ArrayList<>(glyphs.size() - excluded.size());
        for (Glyph glyph : glyphs) {
            if (!excluded.contains(glyph)) {
                body.add(glyph);
            }
        }
        return body;
    }

    // ------------------------------------------------------------------ rows

    /** 1視覚行（段をまたいだ同じ高さの行）。 */
    private record Row(Rectangle2D bounds, List<Glyph> glyphs) {
        double minY() {
            return bounds.getMinY();
        }

        double maxY() {
            return bounds.getMaxY();
        }
    }

    /** 文字矩形を視覚行へまとめる（同じ高さの左右段は1行）。 */
    private static List<Row> rows(List<Glyph> glyphs) {
        List<TextLineLayout.Line> lines = new ArrayList<>(TextLineLayout.lines(glyphs));
        // TextLineLayout は読み順（段ごと）なので、行の高さで並べ直してからまとめる
        lines.sort((a, b) -> {
            int cmp = Double.compare(a.bounds().getMinY(), b.bounds().getMinY());
            return cmp != 0 ? cmp : Double.compare(a.bounds().getMinX(), b.bounds().getMinX());
        });
        List<Row> rows = new ArrayList<>();
        Rectangle2D current = null;
        List<Glyph> currentGlyphs = null;
        for (TextLineLayout.Line line : lines) {
            Rectangle2D b = line.bounds();
            if (current == null || !sameRow(current, b)) {
                if (current != null) {
                    rows.add(new Row(current, currentGlyphs));
                }
                current = b;
                currentGlyphs = new ArrayList<>(line.glyphs());
            } else {
                current = union(current, b);
                currentGlyphs.addAll(line.glyphs());
            }
        }
        if (current != null) {
            rows.add(new Row(current, currentGlyphs));
        }
        return rows;
    }

    /** 2つの矩形が同じ視覚行か（縦の重なりが小さい方の高さの半分超）。 */
    private static boolean sameRow(Rectangle2D a, Rectangle2D b) {
        double top = Math.max(a.getMinY(), b.getMinY());
        double bottom = Math.min(a.getMaxY(), b.getMaxY());
        return bottom - top > Math.min(a.getHeight(), b.getHeight()) / 2;
    }

    // ---------------------------------------------------------------- blocks

    /** 行間の切れ目でまとめたブロック。 */
    private record Block(List<Row> rows, List<Glyph> glyphs) {
        double minY() {
            return rows.get(0).minY();
        }

        double maxY() {
            return rows.get(rows.size() - 1).maxY();
        }
    }

    /** 行を大きな行間でブロックに分割する。 */
    private static List<Block> blocks(List<Row> rows) {
        double normalGap = medianGap(rows);
        double breakGap = Math.max(normalGap * BLOCK_GAP_RATIO, normalGap + BLOCK_GAP_MIN);
        List<Block> blocks = new ArrayList<>();
        int start = 0;
        for (int i = 1; i <= rows.size(); i++) {
            if (i == rows.size()
                    || rows.get(i).minY() - rows.get(i - 1).maxY() > breakGap) {
                List<Row> blockRows = rows.subList(start, i);
                List<Glyph> glyphs = new ArrayList<>();
                for (Row row : blockRows) {
                    glyphs.addAll(row.glyphs());
                }
                blocks.add(new Block(List.copyOf(blockRows), glyphs));
                start = i;
            }
        }
        return blocks;
    }

    /** 行間の中央値（0 以下の重なりは除外。無ければ行高の半分）。 */
    private static double medianGap(List<Row> rows) {
        List<Double> gaps = new ArrayList<>();
        for (int i = 1; i < rows.size(); i++) {
            double gap = rows.get(i).minY() - rows.get(i - 1).maxY();
            if (gap > 0) {
                gaps.add(gap);
            }
        }
        if (gaps.isEmpty()) {
            double height = rows.isEmpty() ? 10 : rows.get(0).bounds().getHeight();
            return Math.max(2, height / 2);
        }
        gaps.sort(Double::compare);
        int mid = gaps.size() / 2;
        return gaps.size() % 2 == 0 ? (gaps.get(mid - 1) + gaps.get(mid)) / 2 : gaps.get(mid);
    }

    /** 文字数が最も多いブロックを本文とみなす。 */
    private static Block mainBlock(List<Block> blocks) {
        Block main = blocks.get(0);
        for (Block block : blocks) {
            if (block.glyphs().size() > main.glyphs().size()) {
                main = block;
            }
        }
        return main;
    }

    private static Rectangle2D union(Rectangle2D a, Rectangle2D b) {
        double minX = Math.min(a.getMinX(), b.getMinX());
        double minY = Math.min(a.getMinY(), b.getMinY());
        double maxX = Math.max(a.getMaxX(), b.getMaxX());
        double maxY = Math.max(a.getMaxY(), b.getMaxY());
        return new Rectangle2D(minX, minY, maxX - minX, maxY - minY);
    }
}
