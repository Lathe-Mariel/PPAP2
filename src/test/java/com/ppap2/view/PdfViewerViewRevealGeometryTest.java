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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/**
 * 赤入れ一覧ジャンプ時の「対象が見えるまで最小限スクロール」の座標計算（改修）を
 * 検証する。ビューポートは 800×600、余白 24px。
 */
class PdfViewerViewRevealGeometryTest {

    private static final double VIEW_W = 800;
    private static final double VIEW_H = 600;
    private static final double MARGIN = 24;

    @Test
    void doesNotScrollWhenTargetIsVisible() {
        assertNull(PdfViewerView.minimalScrollToReveal(
                100, 100, 200, 200, 0, 0, VIEW_W, VIEW_H, MARGIN));
    }

    @Test
    void scrollsDownWhenTargetIsBelowViewport() {
        // ページが表示されていても対象が下にはみ出しているケース
        double[] target = PdfViewerView.minimalScrollToReveal(
                100, 700, 200, 800, 0, 0, VIEW_W, VIEW_H, MARGIN);
        assertNotNull(target);
        assertEquals(0, target[0], 1e-9);
        assertEquals(800 + MARGIN - VIEW_H, target[1], 1e-9);
    }

    @Test
    void scrollsUpWhenTargetIsAboveViewport() {
        double[] target = PdfViewerView.minimalScrollToReveal(
                100, 100, 200, 200, 0, 500, VIEW_W, VIEW_H, MARGIN);
        assertNotNull(target);
        assertEquals(100 - MARGIN, target[1], 1e-9);
    }

    @Test
    void scrollsRightWhenTargetIsOutsideRight() {
        double[] target = PdfViewerView.minimalScrollToReveal(
                900, 100, 1000, 200, 0, 0, VIEW_W, VIEW_H, MARGIN);
        assertNotNull(target);
        assertEquals(1000 + MARGIN - VIEW_W, target[0], 1e-9);
        assertEquals(0, target[1], 1e-9);
    }

    @Test
    void scrollsWhenTargetIsPartiallyVisibleAtBottom() {
        double[] target = PdfViewerView.minimalScrollToReveal(
                100, 550, 200, 650, 0, 0, VIEW_W, VIEW_H, MARGIN);
        assertNotNull(target);
        assertEquals(650 + MARGIN - VIEW_H, target[1], 1e-9);
    }
}
