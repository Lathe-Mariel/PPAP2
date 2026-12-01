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

/** 手書きストローク上の1点。座標は PDF ユーザー空間。 */
public final class InkPoint {

    private final double x;
    private final double y;
    /** 筆圧（0.0〜1.0。JavaFX公開APIに筆圧は無いため既定は固定値）。 */
    private final double pressure;

    public InkPoint(double x, double y, double pressure) {
        this.x = x;
        this.y = y;
        this.pressure = pressure;
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }

    public double getPressure() {
        return pressure;
    }
}
