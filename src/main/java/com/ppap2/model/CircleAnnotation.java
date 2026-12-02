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

import java.util.Objects;

import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * 円囲み（Subtype=Circle）。
 *
 * <p>改修: 塗りつぶし色（PDF の /IC）を持つ。null はカラーなし（塗りつぶさない）。
 * Acrobat Reader の Circle は /Rect から 1pt 内側に楕円を描き、/IC があれば
 * 塗りつぶしてから枠線を描くため、画面・appearance とも同じ寸法・塗りで描く。</p>
 */
public final class CircleAnnotation extends ShapeAnnotation {

    /** 塗りつぶし色（null = カラーなし・改修）。 */
    private Color fillColor;

    public CircleAnnotation(PDAnnotation original, Rectangle2D bounds, Color color, float strokeWidth) {
        this(original, bounds, color, strokeWidth, 1.0);
    }

    public CircleAnnotation(PDAnnotation original, Rectangle2D bounds, Color color,
            float strokeWidth, double opacity) {
        this(original, bounds, color, strokeWidth, opacity, null);
    }

    public CircleAnnotation(PDAnnotation original, Rectangle2D bounds, Color color,
            float strokeWidth, double opacity, Color fillColor) {
        super(original, bounds, color, strokeWidth, opacity);
        this.fillColor = fillColor;
    }

    public CircleAnnotation(Rectangle2D bounds, Color color, float strokeWidth) {
        this(null, bounds, color, strokeWidth);
    }

    /** 塗りつぶし色（null = カラーなし）。 */
    public Color getFillColor() {
        return fillColor;
    }

    /** 塗りつぶし色を設定する（null = カラーなし。編集。dirty になる）。 */
    public void setFillColor(Color fillColor) {
        if (!Objects.equals(this.fillColor, fillColor)) {
            this.fillColor = fillColor;
            markDirty();
        }
    }

    /**
     * Acrobat Reader の Circle appearance と同じ、/Rect から楕円までの内側余白（pt）。
     *
     * <p>Acrobat は /Rect の四辺から 1pt 内側に楕円を描く（A1.pdf の円で確認）。
     * 極端に小さい矩形でも楕円が潰れないよう、短辺の半分より少し小さい値に抑える。</p>
     */
    public static double appearanceInset(double width, double height) {
        return Math.max(0, Math.min(1, Math.min(width, height) / 2 - 0.05));
    }

    @Override
    public String getSubtype() {
        return "Circle";
    }

    @Override
    public boolean sameState(PdfAnnotationObject other) {
        if (!super.sameState(other)) {
            return false;
        }
        return Objects.equals(fillColor, ((CircleAnnotation) other).fillColor);
    }

    @Override
    protected PdfAnnotationObject copyInternal() {
        return new CircleAnnotation(null, getBounds(), getColor(), getStrokeWidth(),
                getOpacity(), fillColor);
    }
}
