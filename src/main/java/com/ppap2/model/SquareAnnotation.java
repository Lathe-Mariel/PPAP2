package com.ppap2.model;

import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/** 矩形囲み（Subtype=Square）。 */
public final class SquareAnnotation extends ShapeAnnotation {

    public SquareAnnotation(PDAnnotation original, Rectangle2D bounds, Color color, float strokeWidth) {
        super(original, bounds, color, strokeWidth);
    }

    public SquareAnnotation(Rectangle2D bounds, Color color, float strokeWidth) {
        this(null, bounds, color, strokeWidth);
    }

    @Override
    public String getSubtype() {
        return "Square";
    }
}
