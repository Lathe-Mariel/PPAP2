package com.ppap2.model;

import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/** 図形注釈（Line/Square/Circle）の基底。 */
public abstract class ShapeAnnotation extends PdfAnnotationObject {

    private float strokeWidth;

    protected ShapeAnnotation(PDAnnotation original, Rectangle2D bounds, Color color,
            float strokeWidth) {
        super(original, bounds, color);
        this.strokeWidth = strokeWidth;
    }

    public float getStrokeWidth() {
        return strokeWidth;
    }

    public void setStrokeWidth(float strokeWidth) {
        this.strokeWidth = Math.max(0.1f, strokeWidth);
        markDirty();
    }
}
