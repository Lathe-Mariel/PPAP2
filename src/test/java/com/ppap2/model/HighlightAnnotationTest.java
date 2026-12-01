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

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import javafx.geometry.Rectangle2D;

/** ハイライトの行矩形群の置き換え（リサイズ・改修）を検証する。 */
class HighlightAnnotationTest {

    @Test
    void setQuadsRecomputesBoundsAndCopyIsIndependent() {
        HighlightAnnotation highlight = new HighlightAnnotation(
                List.of(new Rectangle2D(100, 500, 100, 12),
                        new Rectangle2D(100, 480, 50, 12)),
                HighlightAnnotation.YELLOW);

        assertEquals(100, highlight.getBounds().getMinX(), 0.001);
        assertEquals(480, highlight.getBounds().getMinY(), 0.001);
        assertEquals(100, highlight.getBounds().getWidth(), 0.001);
        assertEquals(32, highlight.getBounds().getHeight(), 0.001,
                "bounds は行矩形群の外接矩形");

        // copyQuads は独立したスナップショット（Undo 用）
        List<Rectangle2D> copy = highlight.copyQuads();
        copy.clear();
        assertEquals(2, highlight.getQuads().size(),
                "copyQuads の変更は元の矩形群に影響しない");

        highlight.markClean();
        assertFalse(highlight.isDirty());
        highlight.setQuads(List.of(new Rectangle2D(120, 500, 200, 12)));

        assertEquals(1, highlight.getQuads().size());
        assertEquals(120, highlight.getBounds().getMinX(), 0.001);
        assertEquals(200, highlight.getBounds().getWidth(), 0.001);
        assertTrue(highlight.isDirty(), "行矩形群の変更で dirty になる");
    }

    @Test
    void setQuadsDoesNotKeepCallerListReference() {
        HighlightAnnotation highlight = new HighlightAnnotation(
                List.of(new Rectangle2D(10, 10, 20, 5)), HighlightAnnotation.YELLOW);
        List<Rectangle2D> callerList = new ArrayList<>(
                List.of(new Rectangle2D(10, 10, 40, 5)));

        highlight.setQuads(callerList);
        callerList.clear();

        assertEquals(1, highlight.getQuads().size(),
                "呼び出し側リストの変更はモデルに影響しない");
        assertEquals(40, highlight.getBounds().getWidth(), 0.001);
    }
}
