package com.ppap2.view;

import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.PdfPage;

import javafx.geometry.Rectangle2D;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;

/**
 * コメント（Subtype=Text）のアイコンノード。PDF上にはアイコンのみ表示（仕様12）。
 */
public final class CommentIconNode extends AnnotationNode {

    private final StackPane icon = new StackPane();
    private final Label emoji = new Label("💬");

    public CommentIconNode(CommentAnnotation model, PdfPage page) {
        super(model, page);
        icon.getStyleClass().add("comment-icon");
        emoji.getStyleClass().add("comment-icon-emoji");
        icon.getChildren().add(emoji);
        content.getChildren().add(icon);
        updateView();
    }

    @Override
    protected void layoutFromModel() {
        Rectangle2D d = displayBounds();
        icon.resizeRelocate(d.getMinX(), d.getMinY(),
                Math.max(10, d.getWidth()), Math.max(10, d.getHeight()));
        Color c = getModel().getColor();
        icon.setStyle("-fx-border-color: rgba(" + toRgb(c) + ",0.9); -fx-border-radius: 50%;"
                + " -fx-background-color: rgba(255,255,255,0.75);");
    }

    private static String toRgb(Color c) {
        return (int) Math.round(c.getRed() * 255) + "," + (int) Math.round(c.getGreen() * 255)
                + "," + (int) Math.round(c.getBlue() * 255);
    }

    @Override
    public CommentAnnotation getModel() {
        return (CommentAnnotation) super.getModel();
    }
}
