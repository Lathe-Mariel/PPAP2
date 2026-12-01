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

/** 円囲み（Subtype=Circle）。 */
public final class CircleAnnotation extends ShapeAnnotation {

    public CircleAnnotation(PDAnnotation original, Rectangle2D bounds, Color color, float strokeWidth) {
        this(original, bounds, color, strokeWidth, 1.0);
    }

    public CircleAnnotation(PDAnnotation original, Rectangle2D bounds, Color color,
            float strokeWidth, double opacity) {
        super(original, bounds, color, strokeWidth, opacity);
    }

    public CircleAnnotation(Rectangle2D bounds, Color color, float strokeWidth) {
        this(null, bounds, color, strokeWidth);
    }

    @Override
    public String getSubtype() {
        return "Circle";
    }

    @Override
    protected PdfAnnotationObject copyInternal() {
        return new CircleAnnotation(null, getBounds(), getColor(), getStrokeWidth(),
                getOpacity());
    }
}
