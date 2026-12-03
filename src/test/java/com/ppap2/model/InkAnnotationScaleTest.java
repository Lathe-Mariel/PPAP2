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

import java.util.List;

import org.junit.jupiter.api.Test;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/** 手書き（Ink）の拡縮（改修: ハンドルドラッグ）を検証する。 */
class InkAnnotationScaleTest {

    private static final Color RED = Color.rgb(220, 40, 40);

    @Test
    void scaleToFitsTargetBounds() {
        InkAnnotation ink = ink(2f, 10, 20, 30, 50);
        Rectangle2D before = ink.getBounds();
        assertEquals(8, before.getMinX(), 0.001);
        assertEquals(18, before.getMinY(), 0.001);
        assertEquals(24, before.getWidth(), 0.001);
        assertEquals(34, before.getHeight(), 0.001);

        Rectangle2D target = new Rectangle2D(0, 0, 50, 70);
        ink.scaleTo(target);

        assertEquals(0, ink.getBounds().getMinX(), 1e-6);
        assertEquals(0, ink.getBounds().getMinY(), 1e-6);
        assertEquals(50, ink.getBounds().getWidth(), 1e-6);
        assertEquals(70, ink.getBounds().getHeight(), 1e-6);
        List<InkPoint> points = ink.getStrokes().get(0).getPoints();
        assertEquals(2, points.get(0).getX(), 1e-6, "線幅パディング分内側");
        assertEquals(2, points.get(0).getY(), 1e-6);
        assertEquals(48, points.get(1).getX(), 1e-6);
        assertEquals(68, points.get(1).getY(), 1e-6);
    }

    @Test
    void horizontalStrokeKeepsVerticalCenter() {
        // 高さ 0 のストロークは縦方向に拡大できないため中央に配置される
        InkAnnotation ink = ink(2f, 10, 30, 40, 30);
        ink.scaleTo(new Rectangle2D(0, 0, 50, 70));

        List<InkPoint> points = ink.getStrokes().get(0).getPoints();
        assertEquals(35, points.get(0).getY(), 1e-6);
        assertEquals(35, points.get(1).getY(), 1e-6);
        assertEquals(2, points.get(0).getX(), 1e-6);
        assertEquals(48, points.get(1).getX(), 1e-6);
    }

    @Test
    void copyAndReplaceRestoresOriginalStrokes() {
        InkAnnotation ink = ink(2f, 10, 20, 30, 50);
        Rectangle2D originalBounds = ink.getBounds();
        List<InkStroke> original = ink.copyStrokes();

        ink.scaleTo(new Rectangle2D(0, 0, 50, 70));
        assertEquals(50, ink.getBounds().getWidth(), 1e-6);

        ink.replaceStrokes(original);
        assertEquals(originalBounds.getMinX(), ink.getBounds().getMinX(), 1e-6);
        assertEquals(originalBounds.getWidth(), ink.getBounds().getWidth(), 1e-6);
        List<InkPoint> points = ink.getStrokes().get(0).getPoints();
        assertEquals(10, points.get(0).getX(), 1e-6);
        assertEquals(20, points.get(0).getY(), 1e-6);
    }

    private static InkAnnotation ink(float strokeWidth, double x0, double y0,
            double x1, double y1) {
        InkStroke stroke = new InkStroke();
        stroke.addPoint(new InkPoint(x0, y0, 0.5));
        stroke.addPoint(new InkPoint(x1, y1, 0.5));
        return new InkAnnotation(null, RED, strokeWidth, 1.0, List.of(stroke));
    }
}
