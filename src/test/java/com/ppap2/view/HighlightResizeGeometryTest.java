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

import java.util.List;

import org.junit.jupiter.api.Test;

import javafx.geometry.Rectangle2D;

/** ハイライトの長さ変更の幾何計算（反対側の端を固定した横方向拡縮）を検証する。 */
class HighlightResizeGeometryTest {

    @Test
    void rightAnchorKeepsRightEdgeAndScalesAllLineLengths() {
        List<Rectangle2D> quads = List.of(
                new Rectangle2D(100, 10, 100, 5),
                new Rectangle2D(100, 20, 40, 5));

        List<Rectangle2D> scaled = AnnotationOverlayController.scaleQuadsHorizontally(
                quads, 200, 0.5);

        assertEquals(150, scaled.get(0).getMinX(), 0.001);
        assertEquals(200, scaled.get(0).getMaxX(), 0.001, "右端（アンカー）は固定");
        assertEquals(50, scaled.get(0).getWidth(), 0.001);
        assertEquals(10, scaled.get(0).getMinY(), 0.001, "縦位置は変更しない");
        assertEquals(5, scaled.get(0).getHeight(), 0.001, "行の高さは変更しない");

        assertEquals(150, scaled.get(1).getMinX(), 0.001);
        assertEquals(170, scaled.get(1).getMaxX(), 0.001);
        assertEquals(20, scaled.get(1).getWidth(), 0.001);
    }

    @Test
    void leftAnchorKeepsLeftEdgeAndScalesAllLineLengths() {
        List<Rectangle2D> quads = List.of(
                new Rectangle2D(100, 10, 100, 5),
                new Rectangle2D(100, 20, 40, 5));

        List<Rectangle2D> scaled = AnnotationOverlayController.scaleQuadsHorizontally(
                quads, 100, 2.0);

        assertEquals(100, scaled.get(0).getMinX(), 0.001, "左端（アンカー）は固定");
        assertEquals(300, scaled.get(0).getMaxX(), 0.001);
        assertEquals(200, scaled.get(0).getWidth(), 0.001);
        assertEquals(180, scaled.get(1).getMaxX(), 0.001);
        assertEquals(80, scaled.get(1).getWidth(), 0.001);
    }
}
