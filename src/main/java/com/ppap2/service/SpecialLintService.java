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
import java.util.Locale;
import java.util.function.IntPredicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.ppap2.adapter.TextRectangleExtractor;
import com.ppap2.adapter.TextRectangleExtractor.Glyph;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.SearchHit;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * 特殊リンタ（改修: 検索パネル「特殊」タブ）。
 *
 * <ul>
 *   <li>クーリエ: フォント名が Courier の文字列をハイライトする</li>
 *   <li>上付き: 周囲の文字より小さく、ベースラインが持ち上げられた文字を
 *       上付き文字としてハイライトする</li>
 * </ul>
 *
 * <p>いずれも PDF へは保存せず、画面上のハイライトのみ（リンタと同じ扱い）。</p>
 */
public final class SpecialLintService {

    /** クーリエのハイライト色。 */
    public static final Color COURIER_COLOR = Color.web("#1565C0");
    /** 上付きのハイライト色。 */
    public static final Color SUPERSCRIPT_COLOR = Color.web("#C62828");
    /** 図写真表リストのハイライト色。 */
    public static final Color FIGURE_TABLE_COLOR = Color.web("#2E7D32");

    /** 図N・表N・写真N・リストN（1〜2桁の数字）に一致するパターン。 */
    private static final Pattern FIGURE_TABLE_PATTERN =
            Pattern.compile("(図|表|写真|リスト)([0-9]{1,2})(?![0-9])");

    /** 上付き用の Unicode 文字（書式ではなく文字自体が上付きのもの）。 */
    private static final String SUPERSCRIPT_CHARS =
            "⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻⁼⁽⁾ⁿⁱ";

    private final TextRectangleExtractor extractor;

    public SpecialLintService(TextRectangleExtractor extractor) {
        this.extractor = extractor;
    }

    /** 全ページから Courier フォントの文字列を検出する。 */
    public List<SearchHit> lintCourier(PdfDocument doc) {
        return lintCourier(doc, COURIER_COLOR);
    }

    /** 全ページから Courier フォントの文字列を指定色で検出する（改修）。 */
    public List<SearchHit> lintCourier(PdfDocument doc, Color color) {
        List<SearchHit> hits = new ArrayList<>();
        if (doc == null) {
            return hits;
        }
        Color hitColor = color == null ? COURIER_COLOR : color;
        for (int pageIndex = 0; pageIndex < doc.getPageCount(); pageIndex++) {
            List<Glyph> glyphs = extractor.getGlyphs(doc.getPage(pageIndex));
            TextContext context = new TextContext(TextLineLayout.lines(glyphs));
            collectRuns(glyphs, context, i -> isCourier(glyphs.get(i)), pageIndex,
                    hitColor, hits);
        }
        return hits;
    }

    /**
     * 全ページから「図N」「表N」「写真N」「リストN」（1〜2桁の数字）を検出する。
     */
    public List<SearchHit> lintFigureTable(PdfDocument doc) {
        return lintFigureTable(doc, FIGURE_TABLE_COLOR);
    }

    /** 図N・表N・写真N・リストN を指定色で検出する（改修）。 */
    public List<SearchHit> lintFigureTable(PdfDocument doc, Color color) {
        List<SearchHit> hits = new ArrayList<>();
        if (doc == null) {
            return hits;
        }
        Color hitColor = color == null ? FIGURE_TABLE_COLOR : color;
        for (int pageIndex = 0; pageIndex < doc.getPageCount(); pageIndex++) {
            List<Glyph> glyphs = extractor.getGlyphs(doc.getPage(pageIndex));
            if (glyphs.isEmpty()) {
                continue;
            }
            StringBuilder raw = new StringBuilder(glyphs.size());
            for (Glyph glyph : glyphs) {
                raw.append(glyph.text());
            }
            // 全角数字も対象にするため、長さ保存で半角へ正規化して照合する
            String normalized = TextNormalizer.normalize(raw.toString(), true, false);
            Matcher matcher = FIGURE_TABLE_PATTERN.matcher(normalized);
            TextContext context = new TextContext(TextLineLayout.lines(glyphs));
            while (matcher.find()) {
                int from = matcher.start();
                int to = matcher.end();
                TextContext.Context ctx = context.around(glyphs, from, to);
                hits.add(new SearchHit(pageIndex, textOf(glyphs, from, to),
                        unionBounds(glyphs, from, to), hitColor,
                        ctx.before(), ctx.after()));
            }
        }
        return hits;
    }

    /** 全ページから上付き文字を検出する。 */
    public List<SearchHit> lintSuperscript(PdfDocument doc) {
        return lintSuperscript(doc, SUPERSCRIPT_COLOR);
    }

    /** 上付き文字を指定色で検出する（改修）。 */
    public List<SearchHit> lintSuperscript(PdfDocument doc, Color color) {
        List<SearchHit> hits = new ArrayList<>();
        if (doc == null) {
            return hits;
        }
        Color hitColor = color == null ? SUPERSCRIPT_COLOR : color;
        for (int pageIndex = 0; pageIndex < doc.getPageCount(); pageIndex++) {
            List<Glyph> glyphs = extractor.getGlyphs(doc.getPage(pageIndex));
            if (glyphs.isEmpty()) {
                continue;
            }
            TextContext context = new TextContext(TextLineLayout.lines(glyphs));
            boolean[] superscript = detectSuperscripts(glyphs);
            collectRuns(glyphs, context, i -> superscript[i], pageIndex,
                    hitColor, hits);
        }
        return hits;
    }

    // ------------------------------------------------------------- courier

    private static boolean isCourier(Glyph glyph) {
        String name = glyph.fontName();
        if (name == null) {
            return false;
        }
        // Courier / CourierNewPSMT / ABCDEF+Courier などを対象にする
        return name.toLowerCase(Locale.ROOT).contains("courier");
    }

    // --------------------------------------------------------- superscript

    /**
     * 上付き文字を判定する。
     *
     * <p>文字抽出順（表示空間の読み順）で前後の文字と比較し、
     * 十分に小さく、かつベースラインが持ち上がっている文字を上付きとする。
     * 連続する上付き文字（"12" など）は隣接する上付き文字から拡張する。</p>
     */
    private static boolean[] detectSuperscripts(List<Glyph> glyphs) {
        int n = glyphs.size();
        boolean[] superscript = new boolean[n];
        for (int i = 0; i < n; i++) {
            Glyph glyph = glyphs.get(i);
            if (glyph.isWhitespace()) {
                continue;
            }
            if (isUnicodeSuperscript(glyph.text())) {
                superscript[i] = true;
                continue;
            }
            boolean left = i > 0 && isRaisedSmaller(glyph, glyphs.get(i - 1));
            boolean right = i + 1 < n && isRaisedSmaller(glyph, glyphs.get(i + 1));
            superscript[i] = left || right;
        }
        // "12" のように上付き文字が連続する場合、2文字目以降も同じ書式とみなす
        boolean changed = true;
        while (changed) {
            changed = false;
            for (int i = 0; i < n; i++) {
                if (superscript[i] || glyphs.get(i).isWhitespace()) {
                    continue;
                }
                boolean joined =
                        (i > 0 && superscript[i - 1]
                                && isAdjacentSameSize(glyphs.get(i), glyphs.get(i - 1)))
                        || (i + 1 < n && superscript[i + 1]
                                && isAdjacentSameSize(glyphs.get(i), glyphs.get(i + 1)));
                if (joined) {
                    superscript[i] = true;
                    changed = true;
                }
            }
        }
        return superscript;
    }

    /** g が context より十分小さく、ベースラインが持ち上げられているか。 */
    private static boolean isRaisedSmaller(Glyph glyph, Glyph context) {
        if (context == null || context.isWhitespace() || context.fontSizePt() <= 0) {
            return false;
        }
        if (glyph.fontSizePt() <= 0 || !nearby(glyph, context)) {
            return false;
        }
        boolean smaller = glyph.fontSizePt() <= context.fontSizePt() * 0.85f;
        // 上付きの持ち上げ量は約 0.33em。小さすぎる持ち上がり（小さな文字を
        // 行内に置いただけ）と、0.45em を超える持ち上がり（すぐ上の別の行との
        // 比較）は上付きとみなさない。
        double rise = context.baselineY() - glyph.baselineY();
        boolean raised = rise >= context.fontSizePt() * 0.2f
                && rise <= context.fontSizePt() * 0.45f;
        return smaller && raised;
    }

    /** 2文字が同じ行・近距離にあるか（ページ内の別の箇所と比較しない）。 */
    private static boolean nearby(Glyph a, Glyph b) {
        double maxSize = Math.max(a.fontSizePt(), b.fontSizePt());
        if (maxSize <= 0) {
            maxSize = 10;
        }
        if (Math.abs(a.baselineY() - b.baselineY()) > maxSize * 1.5) {
            return false;
        }
        // 縦方向に重なっていること。別の行の文字同士を比較しないための前提
        // （持ち上げ量の上限チェックは isRaisedSmaller 側で行う）。
        double overlapY = Math.min(a.bounds().getMaxY(), b.bounds().getMaxY())
                - Math.max(a.bounds().getMinY(), b.bounds().getMinY());
        if (overlapY <= 0) {
            return false;
        }
        double gap = Math.max(0, Math.max(
                a.bounds().getMinX() - b.bounds().getMaxX(),
                b.bounds().getMinX() - a.bounds().getMaxX()));
        return gap <= maxSize * 2.5;
    }

    /** 同じ大きさで隣接しているか（連続する上付き文字の拡張用）。 */
    private static boolean isAdjacentSameSize(Glyph a, Glyph b) {
        if (a.fontSizePt() <= 0 || b.fontSizePt() <= 0) {
            return false;
        }
        double maxSize = Math.max(a.fontSizePt(), b.fontSizePt());
        return Math.abs(a.fontSizePt() - b.fontSizePt()) <= maxSize * 0.1
                && nearby(a, b);
    }

    private static boolean isUnicodeSuperscript(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            if (SUPERSCRIPT_CHARS.indexOf(text.charAt(i)) < 0) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------ hit runs

    /**
     * 対象文字の連続区間を1件のヒットにする。
     * 行をまたぐ・離れすぎる場合は別のヒットに分割する。
     */
    private static void collectRuns(List<Glyph> glyphs,
            TextContext context, IntPredicate eligible,
            int pageIndex, Color color, List<SearchHit> hits) {
        int n = glyphs.size();
        int start = -1;
        for (int i = 0; i <= n; i++) {
            boolean match = i < n && eligible.test(i);
            if (match) {
                if (start < 0) {
                    start = i;
                } else if (!contiguous(glyphs.get(i - 1), glyphs.get(i))) {
                    emitRun(glyphs, context, start, i, pageIndex, color, hits);
                    start = i;
                }
            } else if (start >= 0) {
                emitRun(glyphs, context, start, i, pageIndex, color, hits);
                start = -1;
            }
        }
    }

    private static boolean contiguous(Glyph previous, Glyph current) {
        double maxSize = Math.max(previous.fontSizePt(), current.fontSizePt());
        if (maxSize <= 0) {
            maxSize = 10;
        }
        if (Math.abs(current.baselineY() - previous.baselineY()) > maxSize * 0.75) {
            return false;
        }
        double gap = current.bounds().getMinX() - previous.bounds().getMaxX();
        return gap >= -maxSize * 0.5 && gap <= maxSize * 2.5;
    }

    private static void emitRun(List<Glyph> glyphs, TextContext context,
            int from, int to, int pageIndex, Color color, List<SearchHit> hits) {
        while (from < to && glyphs.get(from).isWhitespace()) {
            from++;
        }
        while (to > from && glyphs.get(to - 1).isWhitespace()) {
            to--;
        }
        if (from >= to) {
            return;
        }
        StringBuilder text = new StringBuilder();
        for (int i = from; i < to; i++) {
            text.append(glyphs.get(i).text());
        }
        // 検索対象リスト用に前後10文字を添える（段組を考慮・改修）
        TextContext.Context hitContext = context.around(glyphs, from, to);
        hits.add(new SearchHit(pageIndex, text.toString(),
                unionBounds(glyphs, from, to), color,
                hitContext.before(), hitContext.after()));
    }

    /** 区間 [from, to) の文字を連結する。 */
    private static String textOf(List<Glyph> glyphs, int from, int to) {
        StringBuilder text = new StringBuilder();
        for (int i = from; i < to; i++) {
            text.append(glyphs.get(i).text());
        }
        return text.toString();
    }

    /** 図N・表N・写真N・リストN（1〜2桁）の一致範囲（テスト用・改修）。 */
    static List<int[]> findFigureTableRanges(String text) {
        List<int[]> ranges = new ArrayList<>();
        Matcher matcher = FIGURE_TABLE_PATTERN.matcher(
                TextNormalizer.normalize(text, true, false));
        while (matcher.find()) {
            ranges.add(new int[]{matcher.start(), matcher.end()});
        }
        return ranges;
    }

    private static Rectangle2D unionBounds(List<Glyph> glyphs, int from, int to) {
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
