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

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.List;

import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;

import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.LineAnnotation;
import com.ppap2.model.LineEnding;
import com.ppap2.model.PdfPage;
import com.ppap2.service.PageCoordinateMapper;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * 選択ツールの複数選択ドラッグの当たり判定（改修）を検証する。
 * 実形状ではなく、選択されたオブジェクトの矩形で判定する。
 */
class SelectionRectDragHitTest {

    private static final Color RED = Color.rgb(220, 40, 40);

    @Test
    void hitInsideSelectedObjectRectangleEvenAwayFromActualShape() {
        PdfPage page = page();
        // 斜めの直線: 矩形の左上付近は実際の線分から離れている
        LineAnnotation line = new LineAnnotation(
                new Point2D(100, 100), new Point2D(300, 300),
                RED, 2f, LineEnding.NONE, LineEnding.NONE);
        page.getAnnotations().add(line);
        // ユーザー空間(100, 300)付近 = 矩形の左下（線分からは離れている）
        Point2D insideRect = PageCoordinateMapper.toDisplay(110, 290, page);

        assertSame(line, AnnotationOverlayController.hitSelectedMoveableRect(
                List.of(line), page, insideRect));
    }

    @Test
    void missOutsideSelectedObjectRectangles() {
        PdfPage page = page();
        LineAnnotation line = new LineAnnotation(
                new Point2D(100, 100), new Point2D(300, 300),
                RED, 2f, LineEnding.NONE, LineEnding.NONE);
        page.getAnnotations().add(line);
        Point2D outside = PageCoordinateMapper.toDisplay(500, 700, page);

        assertNull(AnnotationOverlayController.hitSelectedMoveableRect(
                List.of(line), page, outside));
    }

    @Test
    void highlightIsNotDragTarget() {
        PdfPage page = page();
        HighlightAnnotation highlight = new HighlightAnnotation(
                List.of(new Rectangle2D(100, 100, 100, 10)), RED);
        page.getAnnotations().add(highlight);
        Rectangle2D display = PageCoordinateMapper.rectToDisplay(
                highlight.getBounds(), page);
        Point2D center = new Point2D(
                display.getMinX() + display.getWidth() / 2,
                display.getMinY() + display.getHeight() / 2);

        assertNull(AnnotationOverlayController.hitSelectedMoveableRect(
                List.of(highlight), page, center));
    }

    private static PdfPage page() {
        return new PdfPage(new PDPage(new PDRectangle(600, 800)));
    }
}
