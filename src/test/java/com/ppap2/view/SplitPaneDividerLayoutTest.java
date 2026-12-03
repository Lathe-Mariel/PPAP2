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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * 右サイドパネルの高さ比率（重み）と SplitPane 分割位置の変換（改修）を検証する。
 */
class SplitPaneDividerLayoutTest {

    private static final double EPS = 1e-9;

    @Test
    void equalWeightsProduceEvenDividers() {
        assertArrayEquals(new double[] {0.25, 0.5, 0.75},
                SplitPaneDividerLayout.positionsFromWeights(
                        new double[] {1, 1, 1, 1}), EPS);
    }

    @Test
    void positionsFollowWeightRatio() {
        assertArrayEquals(new double[] {0.5, 0.75},
                SplitPaneDividerLayout.positionsFromWeights(
                        new double[] {2, 1, 1}), EPS);
    }

    @Test
    void invalidWeightsFallBackToEqualShare() {
        assertArrayEquals(new double[] {0.5},
                SplitPaneDividerLayout.positionsFromWeights(
                        new double[] {Double.NaN, -1}), EPS);
        assertArrayEquals(new double[] {0.5},
                SplitPaneDividerLayout.positionsFromWeights(
                        new double[] {Double.POSITIVE_INFINITY, 0}), EPS);
    }

    @Test
    void singlePanelHasNoDivider() {
        assertEquals(0, SplitPaneDividerLayout.positionsFromWeights(
                new double[] {1}).length);
        assertEquals(0, SplitPaneDividerLayout.positionsFromWeights(null).length);
    }

    @Test
    void weightsAreRecoveredFromDividerPositions() {
        assertArrayEquals(new double[] {0.2, 0.3, 0.4, 0.1},
                SplitPaneDividerLayout.weightsFromPositions(
                        new double[] {0.2, 0.5, 0.9}, 4), EPS);
    }

    @Test
    void roundTripKeepsDividerPositions() {
        double[] positions = {0.15, 0.6, 0.85};
        double[] weights = SplitPaneDividerLayout.weightsFromPositions(positions, 4);
        assertArrayEquals(positions,
                SplitPaneDividerLayout.positionsFromWeights(weights), EPS);
    }

    @Test
    void mismatchedOrInvalidPositionsAreIgnored() {
        assertEquals(0, SplitPaneDividerLayout.weightsFromPositions(
                new double[] {0.5}, 3).length);
        assertEquals(0, SplitPaneDividerLayout.weightsFromPositions(
                new double[] {0.6, 0.4}, 3).length);
        assertEquals(0, SplitPaneDividerLayout.weightsFromPositions(
                new double[] {0.5}, 1).length);
    }
}
