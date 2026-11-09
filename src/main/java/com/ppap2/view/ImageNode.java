package com.ppap2.view;

import com.ppap2.model.ImageAnnotation;
import com.ppap2.model.PdfPage;

import javafx.geometry.Rectangle2D;
import javafx.scene.image.ImageView;

/** 画像注釈（Subtype=Stamp）の表示ノード（仕様22）。 */
public final class ImageNode extends AnnotationNode {

    private final ImageView view = new ImageView();

    public ImageNode(ImageAnnotation model, PdfPage page) {
        super(model, page);
        content.getChildren().add(view);
        updateView();
    }

    @Override
    public ImageAnnotation getModel() {
        return (ImageAnnotation) super.getModel();
    }

    @Override
    protected void layoutFromModel() {
        ImageAnnotation image = getModel();
        Rectangle2D display = displayBounds();
        double dw = display.getWidth();
        double dh = display.getHeight();
        int rotation = Math.floorMod((int) Math.round(image.getRotation()), 360);

        // 回転（90/270）時は元の縦横でフィットさせ、中心周りに回す
        double fitW = (rotation == 90 || rotation == 270) ? dh : dw;
        double fitH = (rotation == 90 || rotation == 270) ? dw : dh;
        view.setImage(image.getImage());
        view.setX(display.getMinX() + (dw - fitW) / 2);
        view.setY(display.getMinY() + (dh - fitH) / 2);
        view.setFitWidth(fitW);
        view.setFitHeight(fitH);
        view.setPreserveRatio(false);
        view.setRotate(image.getRotation());
    }
}
