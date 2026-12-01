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

package com.ppap2.viewmodel;

import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.paint.Color;

/**
 * ハイライト1〜3がそれぞれ持つ独自のプロパティ（色と透明度）。
 *
 * <p>ツールボタンを右クリックした「ハイライト設定ダイアログ」で編集され、
 * アプリケーション設定として永続化される。</p>
 */
public final class HighlightSettings {

    private final ObjectProperty<Color> color;
    private final DoubleProperty opacity;

    public HighlightSettings(Color color, double opacity) {
        this.color = new SimpleObjectProperty<>(color);
        this.opacity = new SimpleDoubleProperty(opacity);
    }

    public ObjectProperty<Color> colorProperty() {
        return color;
    }

    public Color getColor() {
        return color.get();
    }

    public void setColor(Color color) {
        this.color.set(color);
    }

    public DoubleProperty opacityProperty() {
        return opacity;
    }

    public double getOpacity() {
        return opacity.get();
    }

    public void setOpacity(double opacity) {
        this.opacity.set(opacity);
    }

    /** annotation へ与える実際の色（不透明な設定色に透明度を適用したもの）。 */
    public Color effectiveColor() {
        Color c = getColor();
        return Color.color(c.getRed(), c.getGreen(), c.getBlue(), getOpacity());
    }
}
