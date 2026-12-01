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

import java.util.ArrayList;
import java.util.List;

import com.ppap2.model.InkPoint;
import com.ppap2.model.InkStroke;

/**
 * 手書きストロークの直線補正（仕様11）。
 *
 * <p>意図しない手ブレを抑えるため、点列に移動平均をかけ、
 * さらに始点・終点を元の位置へ戻す（端点シフト）。
 * 短いストローク（点数不足）やほぼ直線のストロークはそのまま返す。</p>
 */
public final class InkStrokeSmoother {

    /** 移動平均の窓幅（奇数）。大きいほど滑らかになる。 */
    private static final int WINDOW = 5;

    private InkStrokeSmoother() {
    }

    /**
     * ストロークを平滑化する。
     *
     * @param stroke 入力ストローク（変更しない）
     * @return 平滑化された新しいストローク
     */
    public static InkStroke smooth(InkStroke stroke) {
        List<InkPoint> points = stroke.getPoints();
        if (points.size() < WINDOW * 2) {
            return stroke;
        }
        if (isStraightEnough(points)) {
            return stroke;
        }

        List<InkPoint> smoothed = new ArrayList<>(points.size());
        int half = WINDOW / 2;
        for (int i = 0; i < points.size(); i++) {
            if (i == 0 || i == points.size() - 1) {
                // 端点は元の位置を維持する
                smoothed.add(points.get(i));
                continue;
            }
            double sumX = 0;
            double sumY = 0;
            int from = Math.max(0, i - half);
            int to = Math.min(points.size() - 1, i + half);
            for (int j = from; j <= to; j++) {
                sumX += points.get(j).getX();
                sumY += points.get(j).getY();
            }
            int n = to - from + 1;
            InkPoint origin = points.get(i);
            smoothed.add(new InkPoint(sumX / n, sumY / n, origin.getPressure()));
        }
        return toStroke(smoothed);
    }

    /**
     * 入力ストロークが十分まっすぐなら true（そのまま採用する）。
     * 始点-終点を結ぶ線分への最大距離が線幅以下なら直線とみなす。
     */
    private static boolean isStraightEnough(List<InkPoint> points) {
        InkPoint first = points.get(0);
        InkPoint last = points.get(points.size() - 1);
        double dx = last.getX() - first.getX();
        double dy = last.getY() - first.getY();
        double len = Math.hypot(dx, dy);
        if (len < 1) {
            return true;
        }
        for (InkPoint p : points) {
            double cross = Math.abs(dx * (first.getY() - p.getY())
                    - dy * (first.getX() - p.getX())) / len;
            if (cross > 1.5) {
                return false;
            }
        }
        return true;
    }

    private static InkStroke toStroke(List<InkPoint> points) {
        InkStroke result = new InkStroke();
        for (InkPoint p : points) {
            result.addPoint(p);
        }
        return result;
    }
}
