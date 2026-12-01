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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/** 矢印・ラインエンディングの外接矩形と形状を検証する。 */
class LineAnnotationTest {

    private static final Color RED = Color.rgb(220, 40, 40);
    /** Acrobat の ClosedArrow: 半幅は線幅×4.5、長さは半幅/tan30°。 */
    private static final double HALF_WIDTH_2 = 2 * 4.5;
    private static final double LENGTH_2 = HALF_WIDTH_2 / Math.tan(Math.toRadians(30));

    @Test
    void boundsIncludeArrowHeadSoBBoxDoesNotClipIt() {
        LineAnnotation line = new LineAnnotation(
                new Point2D(0, 0), new Point2D(100, 0), RED, 2f,
                LineEnding.NONE, LineEnding.CLOSED_ARROW);

        Rectangle2D bounds = line.getBounds();
        // 横向きの線幅2pt: 矢じりの半幅9pt + 上下の線幅パディング2pt
        assertEquals(2 * HALF_WIDTH_2 + 4, bounds.getHeight(), 0.01,
                "矢じりを含む高さ");
        assertEquals(104, bounds.getWidth(), 0.01, "線分の両端±線幅");
        assertTrue(bounds.getMinY() < -9, "矢じりが下側に広がる");
        assertTrue(bounds.getMaxY() > 9, "矢じりが上側に広がる");

        // エンディングなしなら線分±線幅のみ（従来の矩形）
        line.setEndings(LineEnding.NONE, LineEnding.NONE);
        assertEquals(4, line.getBounds().getHeight(), 0.01);
        assertEquals(104, line.getBounds().getWidth(), 0.01);
    }

    @Test
    void boundsFollowStrokeWidthAndEndingChanges() {
        LineAnnotation line = new LineAnnotation(
                new Point2D(0, 0), new Point2D(100, 0), RED, 2f,
                LineEnding.NONE, LineEnding.CLOSED_ARROW);
        double width2Height = line.getBounds().getHeight();

        line.setStrokeWidth(10f);
        double half10 = 10 * 4.5;
        assertEquals(2 * half10 + 20, line.getBounds().getHeight(), 0.01,
                "線幅変更で矢じりサイズ（線幅比例）と余白が変わる");
        assertTrue(line.getBounds().getHeight() > width2Height);

        line.setEndings(LineEnding.CLOSED_ARROW, LineEnding.CLOSED_ARROW);
        assertEquals(2 * half10 + 20, line.getBounds().getHeight(), 0.01);
        assertEquals(120, line.getBounds().getWidth(), 0.01);
    }

    @Test
    void arrowHeadMatchesAcrobatClosedArrowGeometry() {
        // 線幅2pt: 線端から2pt内側にパス先端、底辺はそこから15.588pt後方、半幅9pt
        LineAnnotation.ArrowHead head = LineAnnotation.arrowHead(
                new Point2D(0, 0), new Point2D(100, 0), 2f);
        assertEquals(98, head.tip().getX(), 0.001);
        assertEquals(0, head.tip().getY(), 0.001);
        assertEquals(98 - LENGTH_2, head.left().getX(), 0.01);
        assertEquals(98 - LENGTH_2, head.right().getX(), 0.01);
        assertEquals(-HALF_WIDTH_2, head.left().getY(), 0.01);
        assertEquals(HALF_WIDTH_2, head.right().getY(), 0.01);
    }

    @Test
    void allEndingShapesAreIncludedInBounds() {
        for (LineEnding ending : LineEnding.values()) {
            if (ending.isNone()) {
                continue;
            }
            LineAnnotation line = new LineAnnotation(
                    new Point2D(0, 0), new Point2D(100, 0), RED, 2f,
                    LineEnding.NONE, ending);
            Rectangle2D bounds = line.getBounds();
            assertTrue(bounds.getHeight() > 4,
                    ending + " は上下に広がる: " + bounds.getHeight());
            assertTrue(bounds.getWidth() > 100,
                    ending + " は線端より外側に広がる: " + bounds.getWidth());
        }
    }

    @Test
    void legacyAndPreviousBoundsAreDetectedForRepair() {
        LineAnnotation line = new LineAnnotation(
                new Point2D(0, 0), new Point2D(100, 0), RED, 2f,
                LineEnding.NONE, LineEnding.CLOSED_ARROW);

        Rectangle2D legacy = new Rectangle2D(-2, -2, 104, 4);
        assertTrue(line.isLegacyArrowBounds(legacy),
                "旧バージョンの外接矩形（線分±線幅）を検出できる");
        // 前バージョン（長さ8pt・半角28°）の外接矩形: 高さ 2*8*sin28° + 4
        double oldHalf = 8 * Math.sin(Math.toRadians(28));
        Rectangle2D previous = new Rectangle2D(-2, -oldHalf - 2, 104, oldHalf * 2 + 4);
        assertTrue(line.isPreviousArrowBounds(previous),
                "前バージョンの閉じた矢印形状の外接矩形を検出できる");
        assertFalse(line.isPreviousArrowBounds(line.getBounds()),
                "新しいAcrobat形状の外接矩形は前バージョン形式ではない");
        assertFalse(line.isLegacyArrowBounds(line.getBounds()),
                "修正後の外接矩形は旧形式ではない");

        line.setEndings(LineEnding.NONE, LineEnding.NONE);
        assertFalse(line.isLegacyArrowBounds(legacy), "エンディングなしは修復対象外");
        assertFalse(line.isPreviousArrowBounds(previous));
    }

    @Test
    void lineTrimShortensOnlyArrowEndings() {
        // 矢印は線幅分（パス先端まで）短縮し、線分が矢じりからはみ出さない
        assertEquals(2, LineAnnotation.lineTrim(LineEnding.CLOSED_ARROW, 2f), 0.001);
        assertEquals(2, LineAnnotation.lineTrim(LineEnding.OPEN_ARROW, 2f), 0.001);
        assertEquals(0, LineAnnotation.lineTrim(LineEnding.NONE, 2f), 0.001);
        assertEquals(0, LineAnnotation.lineTrim(LineEnding.BUTT, 2f), 0.001);
        assertEquals(0, LineAnnotation.lineTrim(LineEnding.DIAMOND, 2f), 0.001);
        assertEquals(0, LineAnnotation.lineTrim(LineEnding.CIRCLE, 2f), 0.001);
        assertEquals(0, LineAnnotation.lineTrim(LineEnding.SQUARE, 2f), 0.001);
    }

    @Test
    void pdfEndingNamesRoundTrip() {
        for (LineEnding ending : LineEnding.values()) {
            assertEquals(ending, LineEnding.ofPdf(ending.getPdfName()));
        }
        assertEquals(LineEnding.CLOSED_ARROW, LineEnding.ofPdf("RClosedArrow"));
        assertEquals(LineEnding.OPEN_ARROW, LineEnding.ofPdf("ROpenArrow"));
        assertEquals(LineEnding.NONE, LineEnding.ofPdf("Slash"));
    }
}
