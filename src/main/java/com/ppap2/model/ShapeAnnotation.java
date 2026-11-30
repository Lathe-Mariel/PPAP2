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
