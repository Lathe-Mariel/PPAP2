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

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/** 検索・リンタの一致位置（1件分）。 */
public final class SearchHit {

    /** 検索対象リストに表示する前後の文字数（改修）。 */
    public static final int CONTEXT_CHARS = 10;

    private final int pageIndex;
    /** 一致文字列。 */
    private final String matchedText;
    /** 一致位置の表示空間矩形。 */
    private final Rectangle2D bounds;
    /** リンタワード（通常検索・特殊リンタでは null）。 */
    private final LinterWord linterWord;
    /** 特殊リンタ（クーリエ・上付き・図写真表リスト）の色。通常検索・ワードリンタでは null。 */
    private Color highlightColor;
    /** 一致箇所の前の文字列（最大 {@link #CONTEXT_CHARS} 文字・改修）。 */
    private final String contextBefore;
    /** 一致箇所の後の文字列（最大 {@link #CONTEXT_CHARS} 文字・改修）。 */
    private final String contextAfter;

    public SearchHit(int pageIndex, String matchedText, Rectangle2D bounds) {
        this(pageIndex, matchedText, bounds, null, null, "", "");
    }

    public SearchHit(int pageIndex, String matchedText, Rectangle2D bounds, LinterWord linterWord) {
        this(pageIndex, matchedText, bounds, linterWord, null, "", "");
    }

    /** 特殊リンタ用: ワードではなく固定色でハイライトするヒット（改修）。 */
    public SearchHit(int pageIndex, String matchedText, Rectangle2D bounds,
            Color highlightColor) {
        this(pageIndex, matchedText, bounds, null, highlightColor, "", "");
    }

    /** 通常検索用: 一致箇所の前後の文字列を持つヒット（改修）。 */
    public SearchHit(int pageIndex, String matchedText, Rectangle2D bounds,
            String contextBefore, String contextAfter) {
        this(pageIndex, matchedText, bounds, null, null, contextBefore, contextAfter);
    }

    /** 特殊リンタ用: 固定色と前後の文字列を持つヒット（改修）。 */
    public SearchHit(int pageIndex, String matchedText, Rectangle2D bounds,
            Color highlightColor, String contextBefore, String contextAfter) {
        this(pageIndex, matchedText, bounds, null, highlightColor,
                contextBefore, contextAfter);
    }

    private SearchHit(int pageIndex, String matchedText, Rectangle2D bounds,
            LinterWord linterWord, Color highlightColor,
            String contextBefore, String contextAfter) {
        this.pageIndex = pageIndex;
        this.matchedText = matchedText;
        this.bounds = bounds;
        this.linterWord = linterWord;
        this.highlightColor = highlightColor;
        this.contextBefore = contextBefore == null ? "" : contextBefore;
        this.contextAfter = contextAfter == null ? "" : contextAfter;
    }

    public int getPageIndex() {
        return pageIndex;
    }

    public String getMatchedText() {
        return matchedText;
    }

    public Rectangle2D getBounds() {
        return bounds;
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
