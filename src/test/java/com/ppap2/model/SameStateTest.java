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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * 作業前スナップショットとの状態比較（Undo の作業一覧反映・改修）の検証。
 */
class SameStateTest {

    private static final Color RED = Color.rgb(220, 40, 40);
    private static final Color BLUE = Color.rgb(40, 80, 220);
    private static final Rectangle2D RECT = new Rectangle2D(10, 10, 20, 20);

    @Test
    void commentMatchesCopyAndDetectsChanges() {
        CommentAnnotation comment = new CommentAnnotation(RECT, "本文", "編集者",
                LocalDateTime.of(2026, 1, 1, 10, 0), CommentStatus.OPEN, RED);
        PdfAnnotationObject snapshot = comment.copy();
        assertTrue(comment.sameState(snapshot), "未変更ならスナップショットと一致");

        comment.setText("変更後");
        assertFalse(comment.sameState(snapshot), "本文の変更を検出");

        comment.setText("本文");
        assertTrue(comment.sameState(snapshot), "本文を戻すと一致");

        comment.setColor(BLUE);
        assertFalse(comment.sameState(snapshot), "色の変更を検出");
    }

    @Test
    void moveAndUndoRestoreMatchesSnapshot() {
        TextMemoAnnotation memo = new TextMemoAnnotation(RECT, "本文", RED,
                TextMemoAnnotation.FONT_GOTHIC, 12);
        PdfAnnotationObject snapshot = memo.copy();

        memo.translate(25, -10);
        assertFalse(memo.sameState(snapshot), "移動を検出");

        memo.translate(-25, 10);
        assertTrue(memo.sameState(snapshot), "移動を戻すと一致");
    }

    @Test
    void textMemoMatchesAllEditableProperties() {
        TextMemoAnnotation memo = new TextMemoAnnotation(RECT, "本文", RED,
                TextMemoAnnotation.FONT_GOTHIC, 12);
        TextMemoAnnotation other = (TextMemoAnnotation) memo.copy();
        assertTrue(memo.sameState(other));

        memo.setFontSize(20);
        assertFalse(memo.sameState(other), "フォントサイズの変更を検出");
        memo.setFontSize(12);
        assertTrue(memo.sameState(other));

        memo.setRotation(90);
        assertFalse(memo.sameState(other), "回転の変更を検出");
    }

    @Test
    void highlightQuadsAreCompared() {
        HighlightAnnotation a = new HighlightAnnotation(
                List.of(RECT, new Rectangle2D(10, 40, 20, 8)), RED);
        HighlightAnnotation same = new HighlightAnnotation(
                List.of(RECT, new Rectangle2D(10, 40, 20, 8)), RED);
        HighlightAnnotation moved = new HighlightAnnotation(
                List.of(RECT, new Rectangle2D(10, 41, 20, 8)), RED);

        assertTrue(a.sameState(same));
        assertFalse(a.sameState(moved), "行矩形の変更を検出");
    }

    @Test
    void inkPointsAndPropertiesAreCompared() {
        InkAnnotation ink = new InkAnnotation(RED, 2f, 1.0);
        InkStroke stroke = new InkStroke();
        stroke.addPoint(new InkPoint(1, 2, 0.5));
        ink.addStroke(stroke);

        InkAnnotation other = (InkAnnotation) ink.copy();
        assertTrue(ink.sameState(other));

        ink.setStrokeWidth(3f);
        assertFalse(ink.sameState(other), "線幅の変更を検出");
        ink.setStrokeWidth(2f);
        assertTrue(ink.sameState(other));

        other.getStrokes().get(0).addPoint(new InkPoint(3, 4, 0.5));
        assertFalse(ink.sameState(other), "ストローク点の追加を検出");
    }

    @Test
    void shapePropertiesAreCompared() {
        SquareAnnotation square = new SquareAnnotation(null, RECT, RED, 2f, 1.0);
        SquareAnnotation other = (SquareAnnotation) square.copy();
        assertTrue(square.sameState(other));

        square.setStrokeWidth(4f);
        assertFalse(square.sameState(other), "図形の線幅変更を検出");
        square.setStrokeWidth(2f);
        assertTrue(square.sameState(other));

        square.setOpacity(0.5);
        assertFalse(square.sameState(other), "不透明度の変更を検出");
    }

    @Test
    void lineEndingsAndPointsAreCompared() {
        LineAnnotation line = new LineAnnotation(null,
                new javafx.geometry.Point2D(0, 0), new javafx.geometry.Point2D(50, 50),
                RED, 2f, LineEnding.NONE, LineEnding.CLOSED_ARROW);
        LineAnnotation other = (LineAnnotation) line.copy();
        assertTrue(line.sameState(other));

        line.setStartEnding(LineEnding.OPEN_ARROW);
        assertFalse(line.sameState(other), "端点形状の変更を検出");
    }
}
