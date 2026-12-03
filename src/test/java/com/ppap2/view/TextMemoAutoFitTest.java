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

package com.ppap2.view;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.ppap2.model.TextMemoAnnotation;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * テキスト編集時の枠サイズ自動調整（改修）を検証する。
 *
 * <p>幅・高さの両方を本文に合わせる。折り返し幅は明示行の最長幅まで伸縮し
 * （ページ内で取れる幅が上限）、もう一方は折り返した行数に応じて伸縮する。
 * 0度は左上、180度は右下、90度は右上、270度は右下の基準位置を固定する。</p>
 */
class TextMemoAutoFitTest {

    private static final Color RED = Color.rgb(220, 40, 40);
    /** 枠サイズの最小値（{@link TextMemoNode} の MIN_EDIT_SIZE と同じ）。 */
    private static final double MIN = 20;
    /** ページ幅に余裕がある場合の折り返し幅上限。 */
    private static final double ROOMY = 1000;

    @Test
    void singleLineShrinksToTextSizeKeepingTopLeft() {
        TextMemoAnnotation memo = memo(new Rectangle2D(100, 500, 160, 60));
        Rectangle2D fit = TextMemoNode.autoFittedBounds(memo, "短い", ROOMY);

        assertEquals(100, fit.getMinX(), 0.01, "0度は左端を固定する");
        assertEquals(560, fit.getMaxY(), 0.01, "0度は上端を固定する");
        assertTrue(fit.getWidth() < 160, "幅も本文に合わせて縮む");
        assertTrue(fit.getWidth() >= MIN, "最小幅を下回らない");
        assertEquals(MIN, fit.getHeight(), 0.01, "1行は最小の高さになる");
    }

    @Test
    void widthFitsLongestExplicitLine() {
        TextMemoAnnotation memo = memo(new Rectangle2D(100, 500, 160, 60));
        Rectangle2D shortLine = TextMemoNode.autoFittedBounds(memo, "ああ", ROOMY);
        Rectangle2D longLine = TextMemoNode.autoFittedBounds(memo, "ああああ", ROOMY);

        assertTrue(longLine.getWidth() > shortLine.getWidth(),
                "長い行に合わせて幅が広がる");
        assertEquals(100, longLine.getMinX(), 0.01);
    }

    @Test
    void longLineGrowsWidthWhenSpaceAvailable() {
        TextMemoAnnotation memo = memo(new Rectangle2D(100, 500, 60, 30));
        Rectangle2D fit = TextMemoNode.autoFittedBounds(
                memo, "ああああああああああ", ROOMY);

        assertTrue(fit.getWidth() > 60, "余白があれば本文に合わせて幅が広がる");
        assertEquals(MIN, fit.getHeight(), 0.01, "1行に収まるので高さは最小");
        assertEquals(530, fit.getMaxY(), 0.01, "上端を固定する");
    }

    @Test
    void longLineWrapsWhenPageWidthIsTheLimit() {
        TextMemoAnnotation memo = memo(new Rectangle2D(100, 500, 60, 30));
        Rectangle2D oneLine = TextMemoNode.autoFittedBounds(memo, "あ", 60);
        Rectangle2D fit = TextMemoNode.autoFittedBounds(
                memo, "ああああああああああ", 60);

        assertEquals(60, fit.getWidth(), 0.01, "ページ端を上限にする");
        assertTrue(fit.getHeight() > oneLine.getHeight(),
                "入りきらない本文は折り返され、高さが伸びる");
        assertEquals(530, fit.getMaxY(), 0.01, "上端を固定する");
    }

    @Test
    void manyLinesGrowDownwardAndWidthShrinks() {
        TextMemoAnnotation memo = memo(new Rectangle2D(100, 500, 160, 30));
        Rectangle2D fit = TextMemoNode.autoFittedBounds(
                memo, "1\n2\n3\n4\n5\n6", ROOMY);

        assertTrue(fit.getHeight() > 30, "行数に応じて高さが伸びる");
        assertEquals(MIN, fit.getWidth(), 0.01, "短い行に合わせて最小幅まで縮む");
        assertEquals(530, fit.getMaxY(), 0.01, "上端を固定する");
    }

    @Test
    void rotation90KeepsRightAndTopEdges() {
        TextMemoAnnotation memo = memo(new Rectangle2D(100, 500, 160, 60));
        memo.setRotation(90);
        Rectangle2D fit = TextMemoNode.autoFittedBounds(memo, "短い", ROOMY);

        assertEquals(260, fit.getMaxX(), 0.01, "90度は右端を固定する");
        assertEquals(560, fit.getMaxY(), 0.01, "90度は上端（折り返し幅）を固定する");
        assertEquals(MIN, fit.getWidth(), 0.01);
        assertTrue(fit.getHeight() < 60, "折り返し幅（高さ）も本文に合わせて縮む");
    }

    @Test
    void rotation180KeepsBottomAndRightEdges() {
        TextMemoAnnotation memo = memo(new Rectangle2D(100, 500, 160, 60));
        memo.setRotation(180);
        Rectangle2D fit = TextMemoNode.autoFittedBounds(memo, "短い", ROOMY);

        assertEquals(500, fit.getMinY(), 0.01, "180度は下端を固定する");
        assertEquals(260, fit.getMaxX(), 0.01, "180度は右端を固定する");
        assertEquals(MIN, fit.getHeight(), 0.01);
        assertTrue(fit.getWidth() < 160, "幅も本文に合わせて縮む");
    }

    @Test
    void rotation270KeepsRightAndBottomEdges() {
        TextMemoAnnotation memo = memo(new Rectangle2D(100, 500, 160, 60));
        memo.setRotation(270);
        Rectangle2D fit = TextMemoNode.autoFittedBounds(memo, "短い", ROOMY);

        assertEquals(260, fit.getMaxX(), 0.01, "270度は右端を固定する");
        assertEquals(500, fit.getMinY(), 0.01, "270度は下端（折り返し幅）を固定する");
        assertEquals(MIN, fit.getWidth(), 0.01);
        assertTrue(fit.getHeight() < 60);
    }

    private static TextMemoAnnotation memo(Rectangle2D bounds) {
        return new TextMemoAnnotation(bounds, "初期", RED,
                TextMemoAnnotation.FONT_GOTHIC, 12f, TextMemoAnnotation.DEFAULT_LINE_SPACING);
    }
}
