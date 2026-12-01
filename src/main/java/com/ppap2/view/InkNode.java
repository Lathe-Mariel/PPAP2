package com.ppap2.view;

import java.util.ArrayList;
import java.util.List;

import com.ppap2.model.InkAnnotation;
import com.ppap2.model.InkPoint;
import com.ppap2.model.InkStroke;
import com.ppap2.model.PdfPage;
import com.ppap2.service.PageCoordinateMapper;

import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.scene.shape.StrokeType;

/** 手書き注釈（Subtype=Ink）の表示ノード。 */
public final class InkNode extends AnnotationNode {

    private final List<Path> paths = new ArrayList<>();

    public InkNode(InkAnnotation model, PdfPage page) {
        super(model, page);
        updateView();
    }

    @Override
    public InkAnnotation getModel() {
        return (InkAnnotation) super.getModel();
    }

    @Override
    protected void layoutFromModel() {
        InkAnnotation ink = getModel();
        content.getChildren().removeAll(paths);
        paths.clear();
        for (InkStroke stroke : ink.getStrokes()) {
            Path path = new Path();
            boolean first = true;
            for (InkPoint p : stroke.getPoints()) {
                javafx.geometry.Point2D d = PageCoordinateMapper.toDisplay(
                        p.getX(), p.getY(), page);
                if (first) {
                    path.getElements().add(new MoveTo(d.getX(), d.getY()));
                    first = false;
                } else {
                    path.getElements().add(new javafx.scene.shape.LineTo(d.getX(), d.getY()));
                }
            }
            if (stroke.getPoints().size() == 1 && !stroke.getPoints().isEmpty()) {
                InkPoint p = stroke.getPoints().get(0);
                javafx.geometry.Point2D d = PageCoordinateMapper.toDisplay(
                        p.getX(), p.getY(), page);
                path.getElements().add(new javafx.scene.shape.LineTo(d.getX() + 0.1, d.getY()));
            }
            path.setStroke(ink.getColor());
            path.setStrokeWidth(Math.max(0.4, ink.getStrokeWidth()));
            path.setStrokeType(StrokeType.CENTERED);
            // Acrobat が生成する Ink の appearance は「1 J 1 j」（丸い線端・
            // 丸い結合）で描かれる。線端・角を丸くしないと、とくに太い
            // ストロークで輪郭が角ばって見え、Acrobat と印象が変わる。
            path.setStrokeLineCap(StrokeLineCap.ROUND);
            path.setStrokeLineJoin(StrokeLineJoin.ROUND);
            path.setFill(null);
            path.setOpacity(ink.getOpacity());
            paths.add(path);
        }
        content.getChildren().addAll(0, paths);
    }
}
