package com.ppap2.view;

import com.ppap2.model.PdfPage;

import javafx.scene.Group;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Pane;

/**
 * 1ページ分の表示ノード。
 *
 * <p>ページ本体は ImageView（PDFRendererでラスタライズ、annotationは描画しない）、
 * 上に annotation オーバーレイ（Group）を重ねる。オーバーレイはページ表示倍率で
 * 一括スケールされる（ノード座標系は表示空間のPDFポイント）。</p>
 */
public final class PageNode extends Pane {

    private final PdfPage page;
    private final ImageView imageView = new ImageView();
    private final Group annotationOverlay = new Group();

    /** annotation 表示・操作の管理（スロット実体化時に設定される）。 */
    private AnnotationOverlayController overlayController;

    public PageNode(PdfPage page) {
        this.page = page;
        getStyleClass().add("page-node");
        imageView.setPreserveRatio(true);
        imageView.setSmooth(true);
        imageView.setMouseTransparent(true);
        getChildren().addAll(imageView, annotationOverlay);
    }

    public PdfPage getPage() {
        return page;
    }

    /** ズームに合わせて表示サイズを更新する。 */
    public void updateSize(double zoom) {
        double w = page.getDisplayWidth() * zoom;
        double h = page.getDisplayHeight() * zoom;
        setPrefSize(w, h);
        imageView.setFitWidth(w);
        imageView.setFitHeight(h);
        annotationOverlay.setScaleX(zoom);
        annotationOverlay.setScaleY(zoom);
    }

    public void setImage(Image image) {
        imageView.setImage(image);
    }

    /** annotation オーバーレイ層。 */
    public Group getAnnotationOverlay() {
        return annotationOverlay;
    }

    void setOverlayController(AnnotationOverlayController controller) {
        this.overlayController = controller;
    }

    AnnotationOverlayController getOverlayController() {
        return overlayController;
    }

    /** スロット破棄時に呼ぶ（モデル変更リスナの解除等）。 */
    void disposeOverlay() {
        if (overlayController != null) {
            overlayController.dispose();
            overlayController = null;
        }
    }
}
