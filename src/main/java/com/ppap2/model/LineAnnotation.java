package com.ppap2.model;

import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/** 直線・取消線・リーダー線・矢印（Subtype=Line）。 */
public final class LineAnnotation extends ShapeAnnotation {

    private Point2D start;
    private Point2D end;
    private ArrowStyle arrowStyle;

    public LineAnnotation(PDAnnotation original, Point2D start, Point2D end, Color color,
            float strokeWidth, ArrowStyle arrowStyle) {
        this(original, start, end, color, strokeWidth, arrowStyle, 1.0);
    }

    public LineAnnotation(PDAnnotation original, Point2D start, Point2D end, Color color,
            float strokeWidth, ArrowStyle arrowStyle, double opacity) {
        super(original, boundsOf(start, end, strokeWidth), color, strokeWidth, opacity);
        this.start = start;
        this.end = end;
        this.arrowStyle = arrowStyle;
    }

    public LineAnnotation(Point2D start, Point2D end, Color color, float strokeWidth,
            ArrowStyle arrowStyle) {
        this(null, start, end, color, strokeWidth, arrowStyle);
    }

    @Override
    public String getSubtype() {
        return "Line";
    }

    public Point2D getStart() {
        return start;
    }

    public Point2D getEnd() {
        return end;
    }

    public ArrowStyle getArrowStyle() {
        return arrowStyle;
    }

    public void setArrowStyle(ArrowStyle arrowStyle) {
        this.arrowStyle = arrowStyle == null ? ArrowStyle.NONE : arrowStyle;
        markDirty();
    }

    /** 始点・終点を設定する。 */
    public void setEndpoints(Point2D newStart, Point2D newEnd) {
        this.start = newStart;
        this.end = newEnd;
        setBounds(boundsOf(newStart, newEnd, getStrokeWidth()));
    }

    /** 中点を中心に回転する（Selectツールの回転編集）。 */
    public void rotate(double angleDegrees) {
        Point2D center = start.midpoint(end);
        double rad = Math.toRadians(angleDegrees);
        Point2D newStart = rotateAround(start, center, rad);
        Point2D newEnd = rotateAround(end, center, rad);
        setEndpoints(newStart, newEnd);
    }

    @Override
    public void translate(double dx, double dy) {
        setEndpoints(start.add(dx, dy), end.add(dx, dy));
    }

    private static Point2D rotateAround(Point2D p, Point2D center, double rad) {
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        double px = p.getX() - center.getX();
        double py = p.getY() - center.getY();
        // PDFユーザー空間はY上向きのため反時計回り
        return new Point2D(center.getX() + px * cos - py * sin,
                center.getY() + px * sin + py * cos);
    }

    @Override
    public PdfAnnotationObject copy() {
        return new LineAnnotation(null, start, end, getColor(), getStrokeWidth(),
                arrowStyle, getOpacity());
    }

    private static Rectangle2D boundsOf(Point2D start, Point2D end, float pad) {
        double minX = Math.min(start.getX(), end.getX()) - pad;
        double minY = Math.min(start.getY(), end.getY()) - pad;
        double maxX = Math.max(start.getX(), end.getX()) + pad;
        double maxY = Math.max(start.getY(), end.getY()) + pad;
        return new Rectangle2D(minX, minY, maxX - minX, maxY - minY);
    }
}
