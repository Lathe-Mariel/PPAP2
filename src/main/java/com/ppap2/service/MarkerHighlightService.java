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

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;

/**
 * マーカー型ハイライト（Acrobat相当）の計算。
 *
 * <p>ドラッグの始点・終点（表示空間）を最も近いテキスト行にスナップし、
 * その間の行をテキストの流れに沿って選ぶ。中間の行は行全体、
 * 始点行・終点行は X 座標でトリミングする。結果は行ごとの矩形群
 * （表示空間）として返し、そのまま QuadPoints 化できる。</p>
 *
 * <p>太いマーカーでなぞった挙動を実現するため、始点がテキスト行から
 * 離れている場合はスナップせず空リストを返す（呼び出し側は矩形ハイライトへ
 * フォールバックする。テキストのないスキャンPDF等）。</p>
 *
 * <p>{@link #selectGlyphs} は Text Select のドラッグ選択（当たり判定拡大）でも
 * 共用される。</p>
 */
public final class MarkerHighlightService {

    /** 始点をテキスト行にスナップする最大距離（行の高さ比）。 */
    private static final double SNAP_RATIO = 2.5;

    /** 行矩形の上下パディング（行の高さ比。マーカーっぽい厚みを持たせる）。 */
    private static final double LINE_PAD_RATIO = 0.2;

    private MarkerHighlightService() {
    }

    /**
     * ドラッグ（始点→終点、表示空間）がなぞったテキストを選ぶ（読み順の文字列）。
     * 始点がテキスト行から離れている（スナップしない）場合は空リスト。
     *
     * <p>行は {@link TextLineLayout} で段（カラム）を考慮して分割する（改修）。
     * 2段組のPDFでは、片方の段を縦になぞった選択が他方の段へ広がらない。</p>
     */
    public static List<Glyph> selectGlyphs(List<Glyph> glyphs, Point2D start,
            Point2D end) {
        List<TextLineLayout.Line> lines = TextLineLayout.lines(glyphs);
        if (lines.isEmpty()) {
            return List.of();
        }
        // 始点は近い行に限ってスナップ。終点は最も近い行（マーカーがなぞった行）。
        int first = nearestLine(lines, start, true);
        int last = nearestLine(lines, end, false);
        if (first < 0 || last < 0) {
            return List.of();
        }
        boolean forward = last > first
                || (last == first && end.getX() >= start.getX());
        List<Glyph> selected = new ArrayList<>();
        for (int i = Math.min(first, last); i <= Math.max(first, last); i++) {
            for (Glyph g : lines.get(i).glyphs()) {
                if (inXRange(g, i, first, last, forward, start, end)) {
                    selected.add(g);
                }
            }
        }
        return selected;
    }

    /**
     * ドラッグ（始点→終点、表示空間）がなぞったテキスト行の矩形群を返す。
     * 始点がどのテキスト行にもスナップしない場合は空リスト。
     */
    public static List<Rectangle2D> computeQuads(List<Glyph> glyphs, Point2D start,
            Point2D end) {
        List<Rectangle2D> quads = new ArrayList<>();
        List<Glyph> line = new ArrayList<>();
        for (Glyph g : selectGlyphs(glyphs, start, end)) {
            if (!line.isEmpty() && !sameLine(line.get(line.size() - 1), g)) {
                quads.add(pad(union(line)));
                line.clear();
            }
            line.add(g);
        }
        if (!line.isEmpty()) {
            quads.add(pad(union(line)));
        }
        return quads;
    }

    // ------------------------------------------------------------------ core

    /** 文字が選択範囲に含まれるか（中心 X で判定）。 */
    private static boolean inXRange(Glyph g, int index, int first, int last,
            boolean forward, Point2D start, Point2D end) {
        if (first == last) {
            // 同一行内: 始点〜終点の X 範囲のみ
            double minX = Math.min(start.getX(), end.getX());
            double maxX = Math.max(start.getX(), end.getX());
            return g.getCenterX() >= minX && g.getCenterX() <= maxX;
        }
        if (index == first) {
            return forward
                    ? g.getCenterX() >= start.getX()
                    : g.getCenterX() <= start.getX();
        }
        if (index == last) {
            return forward
                    ? g.getCenterX() <= end.getX()
                    : g.getCenterX() >= end.getX();
        }
        return true;
    }

    // ----------------------------------------------------------------- lines

    /** 2文字が同じ視覚行に属するか（高さの過半が重なる）。 */
    private static boolean sameLine(Glyph a, Glyph b) {
        double top = Math.max(a.bounds().getMinY(), b.bounds().getMinY());
        double bottom = Math.min(a.bounds().getMaxY(), b.bounds().getMaxY());
        return bottom - top > Math.min(a.bounds().getHeight(), b.bounds().getHeight()) / 2;
    }

    /** 点に最も近い行のインデックス。limitDistance が true なら遠すぎる場合は -1。 */
    private static int nearestLine(List<TextLineLayout.Line> lines, Point2D point,
            boolean limitDistance) {
        int best = -1;
        double bestDist = Double.MAX_VALUE;
        double bestHeight = 1;
        for (int i = 0; i < lines.size(); i++) {
            Rectangle2D b = lines.get(i).bounds();
            double d = distance(point, b);
            if (d < bestDist) {
                bestDist = d;
                best = i;
                bestHeight = Math.max(1, b.getHeight());
            }
        }
        if (best < 0 || (limitDistance && bestDist > bestHeight * SNAP_RATIO)) {
            return -1;
        }
        return best;
    }

    /** 点と矩形の最短距離。 */
    private static double distance(Point2D p, Rectangle2D r) {
        double dx = Math.max(Math.max(r.getMinX() - p.getX(), 0), p.getX() - r.getMaxX());
        double dy = Math.max(Math.max(r.getMinY() - p.getY(), 0), p.getY() - r.getMaxY());
        return Math.hypot(dx, dy);
    }

    /** 選択文字群の矩形を上下に少し広げる（マーカーの厚み）。 */
    private static Rectangle2D pad(Rectangle2D r) {
        double pad = r.getHeight() * LINE_PAD_RATIO / 2;
        return new Rectangle2D(r.getMinX(), r.getMinY() - pad,
                r.getWidth(), r.getHeight() + pad * 2);
    }

    private static Rectangle2D union(List<Glyph> glyphs) {
        double minX = Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        for (Glyph g : glyphs) {
            minX = Math.min(minX, g.bounds().getMinX());
            minY = Math.min(minY, g.bounds().getMinY());
            maxX = Math.max(maxX, g.bounds().getMaxX());
            maxY = Math.max(maxY, g.bounds().getMaxY());
        }
        return new Rectangle2D(minX, minY, maxX - minX, maxY - minY);
    }
}
