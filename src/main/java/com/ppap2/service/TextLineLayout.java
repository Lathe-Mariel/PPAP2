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
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

import com.ppap2.adapter.TextRectangleExtractor.Glyph;

import javafx.geometry.Rectangle2D;

/**
 * 文字矩形を「段（カラム）を考慮した視覚行」へ分割する（改修: 2段組対応）。
 *
 * <p>従来は {@code TextRectangleExtractor} が返す文字列を「直前の文字と同じ高さなら
 * 同一行」という基準だけで連結していた。2段組のPDFでは左右の段が同じ高さに並ぶため
 * 1つの行として扱われ、ページ全体（行全体）が1行になってしまっていた。</p>
 *
 * <p>本クラスは次の順で行を組み立てる。</p>
 * <ol>
 *   <li>高さの重なりで視覚的な「行の帯」を作る（段はまたいだままでよい）。</li>
 *   <li>ページ全体の行カバレッジ（各X位置を覆う行数）から、縦の余白（段間）を検出する。</li>
 *   <li>各行の帯を段間の余白で分割し、段ごとの行（Line）にする。
 *       余白をまたいで文字が続く見出し等は分割しない。</li>
 *   <li>読み順（左の段を上から下、次に右の段を上から下）へ並べる。</li>
 * </ol>
 *
 * <p>結果は {@link com.ppap2.service.MarkerHighlightService}（ドラッグ選択・
 * マーカーハイライト）と {@link com.ppap2.viewmodel.TextSelectionViewModel}
 * （単語・行選択）で共用する。</p>
 */
public final class TextLineLayout {

    /** 段間とみなす「谷」: 周辺ピーク（両側の小さい方）に対する行カバレッジの割合。 */
    private static final double GUTTER_VALLEY_RATIO = 0.5;

    /** 段間の両側に行が存在することの確認に必要な最小行数。 */
    private static final int GUTTER_SIDE_MIN_ROWS = 2;

    /** 段間候補を探す中央領域（コンテンツ幅に対する比率）。 */
    private static final double GUTTER_CENTRAL_MIN = 0.15;
    private static final double GUTTER_CENTRAL_MAX = 0.85;

    /** 段間余白の最小幅（行の高さ比・ポイント）。 */
    private static final double MIN_GUTTER_WIDTH_RATIO = 0.8;
    private static final double MIN_GUTTER_WIDTH = 6;

    /** 段間で行を分割する最小ギャップ（行の高さ比・ポイント）。 */
    private static final double SPLIT_GAP_RATIO = 1.0;
    private static final double MIN_SPLIT_GAP = 6;

    /** 段検出に必要な最小行数（数行だけのページは単段として扱う）。 */
    private static final int MIN_ROWS_FOR_COLUMNS = 4;

    /** 周辺ピークを測る範囲（行の高さ比・ページ幅比の大きい方）。 */
    private static final double GUTTER_PEAK_WINDOW_RATIO = 2.0;
    private static final double GUTTER_PEAK_WINDOW_WIDTH_RATIO = 0.2;

    /**
     * 1つの視覚行（同一段内）。glyphs はX昇順、bounds は表示空間。
     * {@code column} は左から数えた段番号（0＝左段・改修）。
     */
    public record Line(List<Glyph> glyphs, Rectangle2D bounds, int column) {

        /** 段番号を意識しない既存利用向けのコンストラクタ。 */
        public Line(List<Glyph> glyphs, Rectangle2D bounds) {
            this(glyphs, bounds, 0);
        }
    }

    private TextLineLayout() {
    }

    /**
     * 文字矩形を段を考慮した視覚行（読み順）へ分割する。
     * 文字が空なら空リスト。
     */
    public static List<Line> lines(List<Glyph> glyphs) {
        if (glyphs == null || glyphs.isEmpty()) {
            return List.of();
        }
        List<List<Glyph>> rows = clusterRows(glyphs);
        List<Double> gutters = detectGutters(rows);
        List<Segment> segments = new ArrayList<>();
        for (List<Glyph> row : rows) {
            splitAtGutters(row, gutters, segments);
        }
        segments.sort(Comparator
                .comparingInt((Segment s) -> columnIndex(s, gutters))
                .thenComparingDouble(s -> s.minY)
                .thenComparingDouble(s -> s.minX));
        List<Line> result = new ArrayList<>(segments.size());
        for (Segment segment : segments) {
            result.add(new Line(segment.glyphs, segment.bounds(),
                    columnIndex(segment, gutters)));
        }
        return result;
    }

    /** 指定した文字（同一インスタンス）を含む行を返す。見つからなければ null。 */
    public static Line lineContaining(List<Line> lines, Glyph glyph) {
        for (Line line : lines) {
            for (Glyph g : line.glyphs()) {
                if (g == glyph) {
                    return line;
                }
            }
        }
        return null;
    }

    // ----------------------------------------------------------------- rows

    /** 高さの重なりで視覚的な行の帯を作る（段は分離しない）。 */
    private static List<List<Glyph>> clusterRows(List<Glyph> glyphs) {
        List<Glyph> sorted = new ArrayList<>(glyphs);
        sorted.sort(Comparator.comparingDouble(Glyph::getCenterY)
                .thenComparingDouble(Glyph::getCenterX));
        List<List<Glyph>> rows = new ArrayList<>();
        List<Glyph> current = new ArrayList<>();
        for (Glyph g : sorted) {
            if (!current.isEmpty() && !sameRow(current.getLast(), g)) {
                rows.add(current);
                current = new ArrayList<>();
            }
            current.add(g);
        }
        if (!current.isEmpty()) {
            rows.add(current);
        }
        return rows;
    }

    /** 2文字が同じ視覚行の帯に属するか（高さの過半が重なる）。 */
    private static boolean sameRow(Glyph a, Glyph b) {
        double top = Math.max(a.bounds().getMinY(), b.bounds().getMinY());
        double bottom = Math.min(a.bounds().getMaxY(), b.bounds().getMaxY());
        return bottom - top
                > Math.min(a.bounds().getHeight(), b.bounds().getHeight()) / 2;
    }

    // --------------------------------------------------------------- gutters

    /**
     * 縦の段間余白（ガター）の中心Xを検出する。
     *
     * <p>各X位置を覆う「行の数」を数えると、2段組では段間で大きく落ち込み、
     * 次の段で再び増える（谷になる）。単段組では行の終端に向かって減るだけで
     * 再び増えないため、谷とはならない。谷の幅が十分広く、両側に行が存在し、
     * 中央領域にあるものを段間とみなす。</p>
     */
    private static List<Double> detectGutters(List<List<Glyph>> rows) {
        if (rows.size() < MIN_ROWS_FOR_COLUMNS) {
            return List.of();
        }
        double contentMin = Double.MAX_VALUE;
        double contentMax = -Double.MAX_VALUE;
        double heightSum = 0;
        int heightCount = 0;
        for (List<Glyph> row : rows) {
            for (Glyph g : row) {
                contentMin = Math.min(contentMin, g.bounds().getMinX());
                contentMax = Math.max(contentMax, g.bounds().getMaxX());
                heightSum += g.bounds().getHeight();
                heightCount++;
            }
        }
        double width = contentMax - contentMin;
        if (width < 20 || heightCount == 0) {
            return List.of();
        }
        double medianHeight = heightSum / heightCount;
        int bins = (int) Math.ceil(width) + 2;

        // 各X位置を覆う行数を数える（行ごとに区間を塗り、重複は1行1回）。
        int[] coverage = new int[bins];
        int[] diff = new int[bins + 1];
        for (List<Glyph> row : rows) {
            Arrays.fill(diff, 0);
            for (Glyph g : row) {
                int lo = (int) Math.floor(g.bounds().getMinX() - contentMin);
                int hi = (int) Math.ceil(g.bounds().getMaxX() - contentMin);
                lo = Math.max(0, Math.min(bins - 1, lo));
                hi = Math.max(0, Math.min(bins - 1, hi));
                diff[lo]++;
                diff[hi + 1]--;
            }
            int run = 0;
            for (int x = 0; x < bins; x++) {
                run += diff[x];
                if (run > 0) {
                    coverage[x]++;
                }
            }
        }
        int maxCoverage = 0;
        for (int c : coverage) {
            maxCoverage = Math.max(maxCoverage, c);
        }
        if (maxCoverage < MIN_ROWS_FOR_COLUMNS) {
            return List.of();
        }

        int lo = Math.max(0, (int) Math.floor(width * GUTTER_CENTRAL_MIN));
        int hi = Math.min(bins - 1, (int) Math.ceil(width * GUTTER_CENTRAL_MAX));
        double minGutterWidth = Math.max(MIN_GUTTER_WIDTH,
                medianHeight * MIN_GUTTER_WIDTH_RATIO);
        int peakWindow = Math.max(6, (int) Math.round(Math.max(
                medianHeight * GUTTER_PEAK_WINDOW_RATIO,
                width * GUTTER_PEAK_WINDOW_WIDTH_RATIO)));

        // 各Xが「谷」か（両側のピークより十分低く、両側に行がある）。
        boolean[] valley = new boolean[bins];
        for (int x = lo; x <= hi; x++) {
            int leftPeak = 0;
            for (int k = Math.max(0, x - peakWindow); k < x; k++) {
                leftPeak = Math.max(leftPeak, coverage[k]);
            }
            int rightPeak = 0;
            for (int k = x + 1; k <= Math.min(bins - 1, x + peakWindow); k++) {
                rightPeak = Math.max(rightPeak, coverage[k]);
            }
            int lowerPeak = Math.min(leftPeak, rightPeak);
            valley[x] = lowerPeak >= GUTTER_SIDE_MIN_ROWS
                    && coverage[x] <= lowerPeak * GUTTER_VALLEY_RATIO;
        }

        List<Double> gutters = new ArrayList<>();
        int x = lo;
        while (x <= hi) {
            if (!valley[x]) {
                x++;
                continue;
            }
            int bandStart = x;
            while (x <= hi && valley[x]) {
                x++;
            }
            int bandEnd = x - 1;
            boolean interior = bandStart > lo && bandEnd < hi;
            boolean wide = (bandEnd - bandStart + 1) >= minGutterWidth;
            if (interior && wide) {
                // 段間の中央を分割位置にする（行ごとの実際の隙間の中に収まる）
                gutters.add(contentMin + (bandStart + bandEnd) / 2.0);
            }
        }
        return gutters;
    }

    // --------------------------------------------------------------- splits

    /** 1行の帯を段間で分割し、段ごとのセグメントとして追加する。 */
    private static void splitAtGutters(List<Glyph> row, List<Double> gutters,
            List<Segment> out) {
        List<Glyph> sorted = new ArrayList<>(row);
        sorted.sort(Comparator.comparingDouble(g -> g.bounds().getMinX()));
        List<Glyph> current = new ArrayList<>();
        for (Glyph g : sorted) {
            if (!current.isEmpty()) {
                Glyph previous = current.getLast();
                double previousMaxX = previous.bounds().getMaxX();
                double gap = g.bounds().getMinX() - previousMaxX;
                double minGap = Math.max(MIN_SPLIT_GAP,
                        Math.max(previous.bounds().getHeight(), g.bounds().getHeight())
                                * SPLIT_GAP_RATIO);
                boolean gutterGap = false;
                for (double gutter : gutters) {
                    if (gutter >= previousMaxX && gutter <= g.bounds().getMinX()) {
                        gutterGap = true;
                        break;
                    }
                }
                if (gutterGap && gap >= minGap) {
                    out.add(new Segment(current));
                    current = new ArrayList<>();
                }
            }
            current.add(g);
        }
        if (!current.isEmpty()) {
            out.add(new Segment(current));
        }
    }

    /** セグメントの左端がどの段に属するか（左から数えた段間の数）。 */
    private static int columnIndex(Segment segment, List<Double> gutters) {
        int column = 0;
        for (double gutter : gutters) {
            if (segment.minX > gutter) {
                column++;
            }
        }
        return column;
    }

    /** 段内の1行分（文字列・外接矩形を保持）。 */
    private static final class Segment {
        private final List<Glyph> glyphs;
        private final double minX;
        private final double minY;
        private final double maxX;
        private final double maxY;

        Segment(List<Glyph> glyphs) {
            this.glyphs = List.copyOf(glyphs);
            double x0 = Double.MAX_VALUE;
            double y0 = Double.MAX_VALUE;
            double x1 = -Double.MAX_VALUE;
            double y1 = -Double.MAX_VALUE;
            for (Glyph g : glyphs) {
                x0 = Math.min(x0, g.bounds().getMinX());
                y0 = Math.min(y0, g.bounds().getMinY());
                x1 = Math.max(x1, g.bounds().getMaxX());
                y1 = Math.max(y1, g.bounds().getMaxY());
            }
            this.minX = x0;
            this.minY = y0;
            this.maxX = x1;
            this.maxY = y1;
        }

        Rectangle2D bounds() {
            return new Rectangle2D(minX, minY, maxX - minX, maxY - minY);
        }
    }
}
