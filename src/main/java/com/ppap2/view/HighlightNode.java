package com.ppap2.view;

import java.util.ArrayList;
import java.util.List;

import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.PdfPage;
import com.ppap2.service.PageCoordinateMapper;

import javafx.geometry.Rectangle2D;
import javafx.scene.shape.Rectangle;

/** ハイライト（Subtype=Highlight）。行矩形群を半透明で塗る。移動不可（仕様8）。 */
public final class HighlightNode extends AnnotationNode {

    private final List<Rectangle> quads = new ArrayList<>();

    public HighlightNode(HighlightAnnotation model, PdfPage page) {
        super(model, page);
        updateView();
    }

    @Override
    public HighlightAnnotation getModel() {
        return (HighlightAnnotation) super.getModel();
    }

    @Override
    protected void layoutFromModel() {
        HighlightAnnotation highlight = getModel();
        content.getChildren().removeAll(quads);
        quads.clear();
        for (Rectangle2D q : highlight.getQuads()) {
            Rectangle2D d = PageCoordinateMapper.rectToDisplay(q, page);
            Rectangle rect = new Rectangle(d.getMinX(), d.getMinY(),
                    Math.max(1, d.getWidth()), Math.max(1, d.getHeight()));
            rect.setFill(highlight.getColor());
            quads.add(rect);
        }
        content.getChildren().addAll(0, quads);
    }
}
