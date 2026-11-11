package com.ppap2.view;

import java.util.EnumMap;
import java.util.Map;

import com.ppap2.model.ImageAnnotation;
import com.ppap2.model.PdfPage;

import javafx.geometry.Rectangle2D;
import javafx.scene.Cursor;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseEvent;
import javafx.scene.shape.Rectangle;

/**
 * 画像注釈（Subtype=Stamp）の表示ノード（仕様22）。
 *
 * <p>改修: 選択中は4隅にリサイズハンドルを表示し、ハンドルのドラッグで
 * 拡大縮小できる（対角をアンカーとして固定、縦横比は保存）。</p>
 */
public final class ImageNode extends AnnotationNode {

    /** リサイズハンドルの位置（4隅）とカーソル。 */
    public enum ResizeHandle {
        TOP_LEFT(Cursor.NW_RESIZE),
        TOP_RIGHT(Cursor.NE_RESIZE),
        BOTTOM_LEFT(Cursor.SW_RESIZE),
        BOTTOM_RIGHT(Cursor.SE_RESIZE);

        private final Cursor cursor;

        ResizeHandle(Cursor cursor) {
            this.cursor = cursor;
        }

        Cursor cursor() {
            return cursor;
        }
    }

    private static final double HANDLE_SIZE = 8;

    private final ImageView view = new ImageView();
    private final Map<ResizeHandle, Rectangle> handles = new EnumMap<>(ResizeHandle.class);

    public ImageNode(ImageAnnotation model, PdfPage page) {
        super(model, page);
        content.getChildren().add(view);
        for (ResizeHandle position : ResizeHandle.values()) {
            Rectangle handle = new Rectangle(HANDLE_SIZE, HANDLE_SIZE);
            handle.getStyleClass().add("image-resize-handle");
            handle.setCursor(position.cursor());
            handle.setVisible(false);
            // 未選択のときはハンドルを透過し、下のページ操作を邪魔しない
            handle.setMouseTransparent(true);
            handle.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
                AnnotationNode.InteractionHandler handler = getInteractionHandler();
                if (handler != null && handler.resizeStarted(
                        getModel(), this, position, e)) {
                    e.consume();
                }
            });
            handles.put(position, handle);
            content.getChildren().add(handle);
        }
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

        // 4隅にハンドルを配置（中心を角に合わせる）
        for (Map.Entry<ResizeHandle, Rectangle> entry : handles.entrySet()) {
            ResizeHandle position = entry.getKey();
            Rectangle handle = entry.getValue();
            boolean left = position == ResizeHandle.TOP_LEFT
                    || position == ResizeHandle.BOTTOM_LEFT;
            boolean top = position == ResizeHandle.TOP_LEFT
                    || position == ResizeHandle.TOP_RIGHT;
            handle.setX((left ? display.getMinX() : display.getMaxX()) - HANDLE_SIZE / 2);
            handle.setY((top ? display.getMinY() : display.getMaxY()) - HANDLE_SIZE / 2);
        }
    }

    /** 選択中のみハンドルを表示・操作可能にする。 */
    @Override
    protected void onSelectionChanged(boolean selected) {
        for (Rectangle handle : handles.values()) {
            handle.setVisible(selected);
            handle.setMouseTransparent(!selected);
        }
    }
}
