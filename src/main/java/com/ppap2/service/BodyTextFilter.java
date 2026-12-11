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
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import com.ppap2.adapter.TextRectangleExtractor.Glyph;

import javafx.geometry.Rectangle2D;

/**
 * 本文選択の対象になる文字を判定する（改修）。
 *
 * <p>Text Select で本文を選ぶとき、ノンブル・フッター・ランニングヘッダー・
 * コラム・タイトルカット・図・リスト・キャプションなどを選択範囲に含めないため、
 * ページ全体の文字から「本文」だけを取り出す。</p>
 *
 * <p>判定はページ内で最も多い文字サイズを本文の文字サイズとみなし、次の条件で
 * 本文行を組み立てる。</p>
 * <ul>
 *   <li>文字サイズが本文サイズの 0.9〜1.45 倍（見出し・小さい注記を除く）</li>
 *   <li>「図1　タイトル」「表2：…」のように番号の直後に空白・コロンが続く行は
 *       キャプションとして除く（「図3は…」「（図3）」のような本文参照は残す）</li>
 *   <li>同じ段で行間が本文サイズの3倍以内の行をつなげ、文字数が十分多い塊を本文とする
 *       （狭いコラム・図中の文字・ページ端の小さい塊を除く）</li>
 * </ul>
 */
public final class BodyTextFilter {

    /** 本文とみなす文字サイズの下限（本文サイズに対する比率）。 */
    private static final double BODY_FONT_MIN_RATIO = 0.9;
    /** 本文とみなす文字サイズの上限（見出しを含める。タイトル類は除く）。 */
    private static final double BODY_FONT_MAX_RATIO = 1.45;
    /** 同じ本文の塊とみなす行間（本文サイズの倍数）。 */
    private static final double RUN_GAP_RATIO = 3.0;
    /** 本文の塊とみなす最小文字数（最大の塊に対する比率）。 */
    private static final double MIN_RUN_GLYPH_RATIO = 0.2;

    /**
     * 「図1　タイトル」「表2：…」「Figure 3: …」などの番号付き要素のキャプション。
     * 番号の直後に空白・コロンがあるものだけを対象にし、本文中の
     * 「図3は…」「（図3）」のような参照と区別する。
     */
    private static final Pattern NUMBERED_ELEMENT = Pattern.compile(
            "^[\\s　■□●○◎◇◆・*＊]*"
            + "(?:(?:図|表|写真|リスト)[\\s　]*[0-9０-９]{1,3}(?:[\\s　]+|[：:])"
            + "|(?:Fig\\.?|Figure|Table|Listing|Photo)[\\s　]*"
            + "[0-9０-９]{1,3}[\\s　]*[：:.\\-–—])",
            Pattern.CASE_INSENSITIVE);

    private BodyTextFilter() {
    }

    /**
     * 本文の文字矩形だけを元の並び順で返す。
     * 判定できない場合は全文字を返す（従来どおりの選択）。
     */
    public static List<Glyph> bodyGlyphs(List<Glyph> glyphs) {
        if (glyphs == null || glyphs.isEmpty()) {
            return glyphs == null ? List.of() : glyphs;
        }
        List<TextLineLayout.Line> lines = TextLineLayout.lines(glyphs);
        if (lines.size() < 2) {
            return glyphs;
        }
        double bodySize = dominantFontSize(glyphs);
        if (bodySize <= 0) {
            return glyphs;
        }
        List<LineInfo> candidates = new ArrayList<>(lines.size());
        for (TextLineLayout.Line line : lines) {
            LineInfo info = candidate(line, bodySize);
            if (info != null) {
                candidates.add(info);
            }
        }
        if (candidates.isEmpty()) {
            return glyphs;
        }
        List<Run> runs = runs(candidates, bodySize);
        int maxGlyphs = 0;
        for (Run run : runs) {
            maxGlyphs = Math.max(maxGlyphs, run.glyphCount());
        }
        int minGlyphs = Math.max(1, (int) Math.ceil(maxGlyphs * MIN_RUN_GLYPH_RATIO));

        Set<Glyph> body = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Run run : runs) {
            if (run.glyphCount() >= minGlyphs) {
                run.addTo(body, bodySize);
            }
        }
        if (body.isEmpty()) {
            return glyphs;
        }
        List<Glyph> result = new ArrayList<>(body.size());
        for (Glyph glyph : glyphs) {
            if (body.contains(glyph)) {
                result.add(glyph);
            }
        }
        return result;
    }

    // --------------------------------------------------------------- lines

    /** 本文候補の1行。 */
    private record LineInfo(TextLineLayout.Line line) {
        Rectangle2D bounds() {
            return line.bounds();
        }

        List<Glyph> glyphs() {
            return line.glyphs();
        }

        int column() {
            return line.column();
        }
    }

    /** 本文行の候補なら LineInfo、除外する行なら null。 */
    private static LineInfo candidate(TextLineLayout.Line line, double bodySize) {
        if (line.glyphs().isEmpty()) {
            return null;
        }
        double size = medianFontSize(line.glyphs());
        if (size <= 0
                || size < bodySize * BODY_FONT_MIN_RATIO
                || size > bodySize * BODY_FONT_MAX_RATIO) {
            return null;
        }
        String text = lineText(line.glyphs()).strip();
        if (text.isEmpty()) {
            return null;
        }
        // 図・表・写真・リストのキャプション行は本文から除く
        if (NUMBERED_ELEMENT.matcher(text).find()) {
            return null;
        }
        return new LineInfo(line);
    }

    private static String lineText(List<Glyph> glyphs) {
        StringBuilder sb = new StringBuilder(glyphs.size());
        for (Glyph glyph : glyphs) {
            sb.append(glyph.text());
        }
        return sb.toString();
    }

    /** ページで最も多い文字サイズ（0.5pt 単位）。同数なら小さい方。 */
    private static double dominantFontSize(List<Glyph> glyphs) {
        Map<Double, Integer> counts = new HashMap<>();
        for (Glyph glyph : glyphs) {
            if (glyph.isWhitespace()) {
                continue;
            }
            double size = glyphFontSize(glyph);
            if (size <= 0) {
                continue;
            }
            double bucket = Math.round(size * 2) / 2.0;
            counts.merge(bucket, 1, Integer::sum);
        }
        double best = 0;
        int bestCount = 0;
        for (Map.Entry<Double, Integer> entry : counts.entrySet()) {
            if (entry.getValue() > bestCount
                    || (entry.getValue() == bestCount && entry.getKey() < best)) {
                best = entry.getKey();
                bestCount = entry.getValue();
            }
        }
        return best;
    }

    /** 行（または行内のまとまり）の代表文字サイズ（中央値）。 */
    private static double medianFontSize(List<Glyph> glyphs) {
        List<Double> sizes = new ArrayList<>(glyphs.size());
        for (Glyph glyph : glyphs) {
            if (glyph.isWhitespace()) {
                continue;
            }
            double size = glyphFontSize(glyph);
            if (size > 0) {
                sizes.add(size);
            }
        }
        if (sizes.isEmpty()) {
            return 0;
        }
        sizes.sort(Double::compare);
        return sizes.get(sizes.size() / 2);
    }

    /** 文字サイズ（メタデータが無い場合は矩形の高さで代用）。 */
    private static double glyphFontSize(Glyph glyph) {
        if (glyph.fontSizePt() > 0) {
            return glyph.fontSizePt();
        }
        return Math.max(1, glyph.bounds().getHeight());
    }

    // ---------------------------------------------------------------- runs

    /** 同じ段で行間の小さい本文候補行の連なり。 */
    private static final class Run {
        private final List<LineInfo> lines = new ArrayList<>();
        private double maxY = -Double.MAX_VALUE;

        void add(LineInfo line) {
            lines.add(line);
            maxY = Math.max(maxY, line.bounds().getMaxY());
        }

        boolean isEmpty() {
            return lines.isEmpty();
        }

        double maxY() {
            return maxY;
        }

        int glyphCount() {
            int count = 0;
            for (LineInfo line : lines) {
                for (Glyph glyph : line.glyphs()) {
                    if (!glyph.isWhitespace()) {
                        count++;
                    }
                }
            }
            return count;
        }

        /**
         * 本文の対象文字を追加する。同じ行に大きく離れて混ざった小さい注記・
         * 図中文字なども、横方向のまとまりごとの文字サイズで除く
         * （上付き文字のように本文へ隣接する小さい文字は残す）。
         */
        void addTo(Set<Glyph> body, double bodySize) {
            for (LineInfo line : lines) {
                for (List<Glyph> segment : horizontalSegments(line.glyphs(), bodySize)) {
                    double size = medianFontSize(segment);
                    if (size >= bodySize * BODY_FONT_MIN_RATIO
                            && size <= bodySize * BODY_FONT_MAX_RATIO) {
                        body.addAll(segment);
                    }
                }
            }
        }
    }

    /** 行内の文字を、大きな横方向の隙間でまとまりに分ける。 */
    private static List<List<Glyph>> horizontalSegments(List<Glyph> glyphs,
            double bodySize) {
        List<Glyph> sorted = new ArrayList<>(glyphs);
        sorted.sort(Comparator.comparingDouble(glyph -> glyph.bounds().getMinX()));
        double maxGap = bodySize * 2.0;
        List<List<Glyph>> segments = new ArrayList<>();
        List<Glyph> current = new ArrayList<>();
        for (Glyph glyph : sorted) {
            if (!current.isEmpty()) {
                double gap = glyph.bounds().getMinX()
                        - current.get(current.size() - 1).bounds().getMaxX();
                if (gap > maxGap) {
                    segments.add(current);
                    current = new ArrayList<>();
                }
            }
            current.add(glyph);
        }
        if (!current.isEmpty()) {
            segments.add(current);
        }
        return segments;
    }

    /** 段ごとに、行間が本文サイズの3倍以内の行をまとめて塊にする。 */
    private static List<Run> runs(List<LineInfo> candidates, double bodySize) {
        Map<Integer, List<LineInfo>> byColumn = new LinkedHashMap<>();
        for (LineInfo info : candidates) {
            byColumn.computeIfAbsent(info.column(), key -> new ArrayList<>()).add(info);
        }
        double maxGap = bodySize * RUN_GAP_RATIO;
        List<Run> runs = new ArrayList<>();
        for (List<LineInfo> column : byColumn.values()) {
            column.sort(Comparator.comparingDouble(info -> info.bounds().getMinY()));
            Run current = new Run();
            for (LineInfo info : column) {
                if (!current.isEmpty() && info.bounds().getMinY() - current.maxY() > maxGap) {
                    runs.add(current);
                    current = new Run();
                }
                current.add(info);
            }
            if (!current.isEmpty()) {
                runs.add(current);
            }
        }
        return runs;
    }
}
