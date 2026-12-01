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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;

import com.ppap2.model.CircleAnnotation;
import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.InkAnnotation;
import com.ppap2.model.InkPoint;
import com.ppap2.model.InkStroke;
import com.ppap2.model.LineAnnotation;
import com.ppap2.model.LineEnding;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfPage;
import com.ppap2.model.SquareAnnotation;
import com.ppap2.model.StrikeoutAnnotation;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * 投げ縄選択の実形状判定（改修: Ctrl 押下時）を検証する。
 * 表示空間は CropBox 左上原点・Y下向き。600x800 のページで userY = 800 - displayY。
 */
class AnnotationHitTestServiceTest {

    private static final Color RED = Color.rgb(220, 40, 40);
    private final AnnotationHitTestService hitTest = new AnnotationHitTestService();

    @Test
    void preciseLassoIgnoresBoundingBoxOfDiagonalLine() {
        PdfPage page = page();
        // user (100,100)-(300,300) → display (100,700)-(300,500)
        LineAnnotation line = new LineAnnotation(null, new Point2D(100, 100),
                new Point2D(300, 300), RED, 2f, LineEnding.NONE, LineEnding.NONE);

        // 外接矩形の左上隅（直線から離れた場所）
        List<Point2D> away = rect(105, 505, 15, 15);
        assertTrue(hits(line, page, away, false), "通常は外接矩形で選択される");
        assertFalse(hits(line, page, away, true), "実形状では直線に触れていないため選択されない");

        // 直線を横切る投げ縄
        List<Point2D> crossing = rect(195, 595, 10, 10);
        assertTrue(hits(line, page, crossing, true), "直線を横切れば選択される");
    }

    @Test
    void preciseLassoIgnoresSquareInterior() {
        PdfPage page = page();
        SquareAnnotation square = new SquareAnnotation(
                new Rectangle2D(100, 100, 100, 100), RED, 2f);

        List<Point2D> inside = rect(140, 640, 20, 20);
        assertTrue(hits(square, page, inside, false));
        assertFalse(hits(square, page, inside, true), "四角の内側だけでは輪郭に触れない");

        List<Point2D> onOutline = rect(95, 645, 10, 10);
        assertTrue(hits(square, page, onOutline, true), "輪郭線に触れれば選択される");
    }

    @Test
    void preciseLassoIgnoresGapBetweenHighlightQuads() {
        PdfPage page = page();
        HighlightAnnotation highlight = new HighlightAnnotation(List.of(
                new Rectangle2D(100, 500, 200, 10),   // display y 290..300
                new Rectangle2D(100, 450, 200, 10)),  // display y 340..350
                HighlightAnnotation.YELLOW);

        List<Point2D> gap = rect(150, 315, 100, 10);
        assertTrue(hits(highlight, page, gap, false), "外接矩形は2行の間も含む");
        assertFalse(hits(highlight, page, gap, true), "行と行の間はハイライトではない");
        assertTrue(hits(highlight, page, rect(150, 292, 100, 6), true));
    }

    @Test
    void preciseLassoUsesStrikeoutLineNotTextArea() {
        PdfPage page = page();
        StrikeoutAnnotation strikeout = new StrikeoutAnnotation(null, RED, 1f, 1.0,
                List.of(new Rectangle2D(100, 500, 200, 10))); // display y 290..300, 線 y=295

        List<Point2D> nearTop = rect(150, 291, 100, 1.5);
        assertTrue(hits(strikeout, page, nearTop, false));
        assertFalse(hits(strikeout, page, nearTop, true), "取消し線そのものに触れていない");

        assertTrue(hits(strikeout, page, rect(150, 294, 100, 2), true));
    }

    @Test
    void preciseLassoUsesInkStrokeNotBoundingBox() {
        PdfPage page = page();
        InkStroke stroke = new InkStroke();
        stroke.addPoint(new InkPoint(100, 100, 0.5));
        stroke.addPoint(new InkPoint(300, 300, 0.5));
        InkAnnotation ink = new InkAnnotation(null, RED, 2f, 1.0, List.of(stroke));

        List<Point2D> away = rect(105, 505, 15, 15);
        assertTrue(hits(ink, page, away, false));
        assertFalse(hits(ink, page, away, true));

        assertTrue(hits(ink, page, rect(195, 595, 10, 10), true));
    }

    @Test
    void preciseLassoIgnoresCircleInterior() {
        PdfPage page = page();
        CircleAnnotation circle = new CircleAnnotation(
                new Rectangle2D(100, 100, 100, 100), RED, 2f);

        List<Point2D> inside = rect(140, 640, 20, 20);
        assertTrue(hits(circle, page, inside, false));
        assertFalse(hits(circle, page, inside, true), "円の内側だけでは輪郭に触れない");

        assertTrue(hits(circle, page, rect(195, 645, 10, 10), true));
    }

    private boolean hits(PdfAnnotationObject model, PdfPage page, List<Point2D> polygon,
            boolean objectGeometry) {
        return hitTest.lassoHits(List.of(model), page, polygon, objectGeometry)
                .contains(model);
    }

    private static PdfPage page() {
        return new PdfPage(new PDPage(new PDRectangle(600, 800)));
    }

    private static List<Point2D> rect(double x, double y, double w, double h) {
        return List.of(new Point2D(x, y), new Point2D(x + w, y),
                new Point2D(x + w, y + h), new Point2D(x, y + h));
    }
}
