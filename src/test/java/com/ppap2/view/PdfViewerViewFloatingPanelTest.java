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

import org.junit.jupiter.api.Test;

/**
 * フローティングパネルを横スクロールバーに重ならない位置へ移動する計算（改修）のテスト。
 */
class PdfViewerViewFloatingPanelTest {

    /** パネルと横スクロールバーの間隔（PANEL_BOTTOM_GAP）。 */
    private static final double GAP = 4;

    @Test
    void liftsPanelAboveVisibleHorizontalBar() {
        assertEquals(-(14 + GAP), PdfViewerView.floatingPanelOffset(14), 1e-9);
        assertEquals(-(20 + GAP), PdfViewerView.floatingPanelOffset(20), 1e-9);
    }

    @Test
    void keepsSmallGapWhenBarIsHidden() {
        assertEquals(-GAP, PdfViewerView.floatingPanelOffset(0), 1e-9);
    }

    @Test
    void negativeHeightIsTreatedAsHidden() {
        assertEquals(-GAP, PdfViewerView.floatingPanelOffset(-5), 1e-9);
    }
}
