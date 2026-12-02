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

/**
 * SplitPane のディバイダー位置（累積比率）と、パネルごとの高さ比率（重み）の
 * 相互変換を行う純粋計算（改修）。
 *
 * <p>右サイドパネルの各パネルの高さを永続化・復元するために使う。
 * JavaFX のコントロールを生成しないため、単体テストできる。</p>
 */
final class SplitPaneDividerLayout {

    private SplitPaneDividerLayout() {
    }

    /**
     * 各パネルの重みから {@code SplitPane.setDividerPositions} に渡す累積位置を求める。
     *
     * <p>例: 重み {2, 1, 1} → 分割位置 {0.5, 0.75}。重みが不正（NaN・無限大・0以下）
     * な要素は 1.0 として扱う。パネルが2つ未満なら空配列を返す。</p>
     */
    static double[] positionsFromWeights(double[] weights) {
        if (weights == null || weights.length < 2) {
            return new double[0];
        }
        double[] normalized = new double[weights.length];
        double total = 0;
        for (int i = 0; i < weights.length; i++) {
            normalized[i] = isValidWeight(weights[i]) ? weights[i] : 1.0;
            total += normalized[i];
        }
        double[] positions = new double[weights.length - 1];
        double cumulative = 0;
        for (int i = 0; i < positions.length; i++) {
            cumulative += normalized[i];
            positions[i] = cumulative / total;
        }
        return positions;
    }

    /**
     * {@code SplitPane.getDividerPositions()} の累積位置から、各パネルの重み（合計 1）を
     * 求める。
     *
     * <p>{@code positions} の要素数が {@code count - 1} でない場合、または位置が
     * 昇順でない場合は、現在の配置を読み取れないため空配列を返す。</p>
     */
    static double[] weightsFromPositions(double[] positions, int count) {
        if (count < 2 || positions == null || positions.length != count - 1) {
            return new double[0];
        }
        double[] weights = new double[count];
        double start = 0;
        for (int i = 0; i < count; i++) {
            double end = i < positions.length ? positions[i] : 1.0;
            double share = end - start;
            if (!(Double.isFinite(share) && share > 0)) {
                return new double[0];
            }
            weights[i] = share;
            start = end;
        }
        return weights;
    }

    private static boolean isValidWeight(double value) {
        return Double.isFinite(value) && value > 0;
    }
}
