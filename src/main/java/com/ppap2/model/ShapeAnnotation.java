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

import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/** 図形注釈（Line/Square/Circle）の基底。 */
public abstract class ShapeAnnotation extends PdfAnnotationObject {

    private float strokeWidth;
    /** 不透明度（0.0〜1.0）。他ツールの /CA、または編集で変化する。 */
    private double opacity;

    protected ShapeAnnotation(PDAnnotation original, Rectangle2D bounds, Color color,
            float strokeWidth) {
        this(original, bounds, color, strokeWidth, 1.0);
    }

    protected ShapeAnnotation(PDAnnotation original, Rectangle2D bounds, Color color,
            float strokeWidth, double opacity) {
        super(original, bounds, color);
        this.strokeWidth = strokeWidth;
        this.opacity = clampOpacity(opacity);
    }

    public float getStrokeWidth() {
        return strokeWidth;
    }

    public void setStrokeWidth(float strokeWidth) {
        this.strokeWidth = Math.max(0.1f, strokeWidth);
        markDirty();
    }

    public double getOpacity() {
        return opacity;
    }

    public void setOpacity(double opacity) {
        this.opacity = clampOpacity(opacity);
        markDirty();
    }

    private static double clampOpacity(double v) {
        return Math.max(0.05, Math.min(1, v));
    }

    @Override
    public boolean sameState(PdfAnnotationObject other) {
        if (!super.sameState(other)) {
            return false;
        }
        ShapeAnnotation shape = (ShapeAnnotation) other;
        return same(strokeWidth, shape.strokeWidth) && same(opacity, shape.opacity);
    }
}
