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
