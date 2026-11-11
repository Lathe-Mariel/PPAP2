package com.ppap2.view;

import com.ppap2.model.ArrowStyle;
import com.ppap2.model.CircleAnnotation;
import com.ppap2.model.LineAnnotation;
import com.ppap2.model.PdfPage;
import com.ppap2.model.SquareAnnotation;
import com.ppap2.service.PageCoordinateMapper;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.shape.Ellipse;
import javafx.scene.shape.Line;
import javafx.scene.shape.Rectangle;

/** 図形注釈（Line/Square/Circle）の表示ノード。 */
public final class ShapeNode extends AnnotationNode {

    public ShapeNode(com.ppap2.model.ShapeAnnotation model, PdfPage page) {
        super(model, page);
        updateView();
    }

    @Override
    public com.ppap2.model.ShapeAnnotation getModel() {
        return (com.ppap2.model.ShapeAnnotation) super.getModel();
    }

    @Override
    protected void layoutFromModel() {
        content.getChildren().clear();
        com.ppap2.model.ShapeAnnotation shape = getModel();
        // 他ツールの /CA 等で読み込んだ不透明度を本体に反映（選択枠は含めない）
        content.setOpacity(shape.getOpacity());
        switch (shape) {
            case LineAnnotation line -> layoutLine(line);
            case SquareAnnotation square -> {
                Rectangle2D d = displayBounds();
                Rectangle rect = new Rectangle(d.getMinX(), d.getMinY(),
                        d.getWidth(), d.getHeight());
                rect.setFill(null);
                rect.setStroke(shape.getColor());
                rect.setStrokeWidth(Math.max(0.4, shape.getStrokeWidth()));
                content.getChildren().add(rect);
            }
            case CircleAnnotation circle -> {
                Rectangle2D d = displayBounds();
                Ellipse ellipse = new Ellipse(d.getMinX() + d.getWidth() / 2,
                        d.getMinY() + d.getHeight() / 2,
                        d.getWidth() / 2, d.getHeight() / 2);
                ellipse.setFill(null);
                ellipse.setStroke(shape.getColor());
                ellipse.setStrokeWidth(Math.max(0.4, shape.getStrokeWidth()));
                content.getChildren().add(ellipse);
            }
            default -> {
            }
        }
    }

    private void layoutLine(LineAnnotation line) {
        Point2D s = PageCoordinateMapper.toDisplay(
                line.getStart().getX(), line.getStart().getY(), page);
        Point2D e = PageCoordinateMapper.toDisplay(
                line.getEnd().getX(), line.getEnd().getY(), page);
        Line node = new Line(s.getX(), s.getY(), e.getX(), e.getY());
        node.setStroke(line.getColor());
        node.setStrokeWidth(Math.max(0.4, line.getStrokeWidth()));
        content.getChildren().add(node);

        ArrowStyle style = line.getArrowStyle();
        double size = Math.max(8, line.getStrokeWidth() * 3);
        if (style == ArrowStyle.START_ARROW || style == ArrowStyle.BOTH_ARROW) {
            content.getChildren().add(arrowHead(e, s, size, line));
        }
        if (style == ArrowStyle.END_ARROW || style == ArrowStyle.BOTH_ARROW) {
            content.getChildren().add(arrowHead(s, e, size, line));
        }
    }

    private Line arrowHead(Point2D from, Point2D tip, double size, LineAnnotation line) {
        Point2D dir = from.subtract(tip).normalize().multiply(size);
        Point2D left = tip.add(rotate(dir, Math.toRadians(28)));
        Point2D right = tip.add(rotate(dir, Math.toRadians(-28)));
        Line head = new Line(left.getX(), left.getY(), right.getX(), right.getY());
        head.setStroke(line.getColor());
        head.setStrokeWidth(Math.max(0.4, line.getStrokeWidth()));
        return head;
    }

    private static Point2D rotate(Point2D v, double rad) {
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        return new Point2D(v.getX() * cos - v.getY() * sin, v.getX() * sin + v.getY() * cos);
    }
}
