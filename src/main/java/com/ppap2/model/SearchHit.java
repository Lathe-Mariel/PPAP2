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

package com.ppap2.model;

import java.util.List;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/** 検索・リンタの一致位置（1件分）。 */
public final class SearchHit {

    /** 検索対象リストに表示する前後の文字数（改修）。 */
    public static final int CONTEXT_CHARS = 10;

    private final int pageIndex;
    /** 一致文字列。 */
    private final String matchedText;
    /** 一致位置の表示空間矩形（複数行にまたがる場合は全体の外接矩形）。 */
    private final Rectangle2D bounds;
    /** 一致位置を行ごとに分割した表示空間矩形（ハイライト描画用・改修）。 */
    private final List<Rectangle2D> segments;
    /** リンタワード（通常検索・特殊リンタでは null）。 */
    private final LinterWord linterWord;
    /** 特殊リンタ（クーリエ・上付き・図写真表リスト）の色。通常検索・ワードリンタでは null。 */
    private Color highlightColor;
    /** 一致箇所の前の文字列（最大 {@link #CONTEXT_CHARS} 文字・改修）。 */
    private final String contextBefore;
    /** 一致箇所の後の文字列（最大 {@link #CONTEXT_CHARS} 文字・改修）。 */
    private final String contextAfter;

    public SearchHit(int pageIndex, String matchedText, Rectangle2D bounds) {
        this(pageIndex, matchedText, bounds, null, null, null, "", "");
    }

    public SearchHit(int pageIndex, String matchedText, Rectangle2D bounds, LinterWord linterWord) {
        this(pageIndex, matchedText, bounds, null, linterWord, null, "", "");
    }

    /** 特殊リンタ用: ワードではなく固定色でハイライトするヒット（改修）。 */
    public SearchHit(int pageIndex, String matchedText, Rectangle2D bounds,
            Color highlightColor) {
        this(pageIndex, matchedText, bounds, null, null, highlightColor, "", "");
    }

    /** 通常検索用: 一致箇所の前後の文字列を持つヒット（改修）。 */
    public SearchHit(int pageIndex, String matchedText, Rectangle2D bounds,
            String contextBefore, String contextAfter) {
        this(pageIndex, matchedText, bounds, null, null, null,
                contextBefore, contextAfter);
    }

    /** 特殊リンタ用: 固定色と前後の文字列を持つヒット（改修）。 */
    public SearchHit(int pageIndex, String matchedText, Rectangle2D bounds,
            Color highlightColor, String contextBefore, String contextAfter) {
        this(pageIndex, matchedText, bounds, null, null, highlightColor,
                contextBefore, contextAfter);
    }

    /** 行をまたぐ一致を、行ごとの矩形（segments）付きで作る（リンタ用・改修）。 */
    public SearchHit(int pageIndex, String matchedText, List<Rectangle2D> segments,
            LinterWord linterWord) {
        this(pageIndex, matchedText, union(segments), segments, linterWord, null, "", "");
    }

    /** 行をまたぐ一致を、行ごとの矩形（segments）付きで作る（通常検索用・改修）。 */
    public SearchHit(int pageIndex, String matchedText, List<Rectangle2D> segments,
            String contextBefore, String contextAfter) {
        this(pageIndex, matchedText, union(segments), segments, null, null,
                contextBefore, contextAfter);
    }

    private SearchHit(int pageIndex, String matchedText, Rectangle2D bounds,
            List<Rectangle2D> segments, LinterWord linterWord, Color highlightColor,
            String contextBefore, String contextAfter) {
        this.pageIndex = pageIndex;
        this.matchedText = matchedText;
        if (segments == null) {
            this.segments = bounds == null ? List.of() : List.of(bounds);
        } else {
            this.segments = List.copyOf(segments);
        }
        this.bounds = bounds != null ? bounds
                : (this.segments.isEmpty() ? null : union(this.segments));
        this.linterWord = linterWord;
        this.highlightColor = highlightColor;
        this.contextBefore = contextBefore == null ? "" : contextBefore;
        this.contextAfter = contextAfter == null ? "" : contextAfter;
    }

    /** 矩形群の外接矩形（空なら null）。 */
    private static Rectangle2D union(List<Rectangle2D> rects) {
        if (rects == null || rects.isEmpty()) {
            return null;
        }
        double minX = Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        for (Rectangle2D r : rects) {
            minX = Math.min(minX, r.getMinX());
            minY = Math.min(minY, r.getMinY());
            maxX = Math.max(maxX, r.getMaxX());
            maxY = Math.max(maxY, r.getMaxY());
        }
        return new Rectangle2D(minX, minY, maxX - minX, maxY - minY);
    }

    public int getPageIndex() {
        return pageIndex;
    }

    public String getMatchedText() {
        return matchedText;
    }

    /**
     * 一致位置の外接矩形（スクロール・ジャンプ用）。
     * 複数行にまたがる一致では両方の行を含む大きめの矩形になる。
     */
    public Rectangle2D getBounds() {
        return bounds;
    }

    /**
     * 一致位置を行ごとに分割した矩形（ハイライト描画用・改修）。
     * 行をまたがない一致では外接矩形1件。
     */
    public List<Rectangle2D> getSegments() {
        return segments;
    }

    public LinterWord getLinterWord() {
        return linterWord;
    }

    /**
     * ハイライト色。ワードリンタならワード色、特殊リンタなら固定色、
     * 通常検索なら null（通常検索は専用の強調色で描画する）。
     */
    public Color getHighlightColor() {
        return linterWord != null ? linterWord.getColor() : highlightColor;
    }

    /** 特殊リンタの色を変更する（設定で色を変えたとき・改修）。 */
    public void setHighlightColor(Color color) {
        if (linterWord == null) {
            this.highlightColor = color;
        }
    }

    /** 一致箇所の前の文字列（最大 {@link #CONTEXT_CHARS} 文字）。 */
    public String getContextBefore() {
        return contextBefore;
    }

    /** 一致箇所の後の文字列（最大 {@link #CONTEXT_CHARS} 文字）。 */
    public String getContextAfter() {
        return contextAfter;
    }
}
