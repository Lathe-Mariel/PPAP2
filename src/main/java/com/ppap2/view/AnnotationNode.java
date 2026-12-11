/*
 * SPDX-License-Identifier: Apache-2.0
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.ppap2.view;

import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfPage;
import com.ppap2.service.PageCoordinateMapper;

import javafx.event.EventHandler;
import javafx.scene.Cursor;
import javafx.geometry.Bounds;
import javafx.geometry.Rectangle2D;
import javafx.scene.Group;
import javafx.scene.input.MouseEvent;
import javafx.scene.shape.Rectangle;

/**
 * annotation 表示ノードの基底。オーバーレイはページ表示倍率で一括スケールされるため、
 * ノードの座標系は表示空間（CropBox左上原点・Y下向き・PDFポイント）。
 */
public abstract class AnnotationNode extends Group {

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

    /** リサイズハンドルの一辺の長さ（表示空間pt）。 */
    protected static final double HANDLE_SIZE = 8;

    /** 選択矩形（点線）をコンテンツから外側へ広げる量（表示空間pt）。 */
    protected static final double SELECTION_MARGIN = 3;

    /**
     * 選択矩形をコンテンツから外側へ広げる量。サブクラスで調整できる。
     */
    protected double selectionMargin() {
        return SELECTION_MARGIN;
    }

    /** ノード上のマウス操作をコントローラへ横流しする口。 */
    public interface InteractionHandler {
        void pressed(PdfAnnotationObject model, AnnotationNode node, MouseEvent e);

        void dragged(PdfAnnotationObject model, AnnotationNode node, MouseEvent e);

        void released(PdfAnnotationObject model, AnnotationNode node, MouseEvent e);

        void clicked(PdfAnnotationObject model, AnnotationNode node, MouseEvent e);

        /** リサイズハンドルを押した。イベントを消費するなら true を返す。 */
        boolean resizeStarted(PdfAnnotationObject model, AnnotationNode node,
                ResizeHandle handle, MouseEvent e);
    }

    private final PdfAnnotationObject model;
    /** この annotation が属するページ（表示座標変換用）。 */
    protected final PdfPage page;
    /** annotation の本体（選択枠より下層）。 */
    protected final Group content = new Group();
    private final Rectangle selectionRect = new Rectangle();
    private final Runnable changeListener = this::updateView;

    private InteractionHandler handler;

    protected AnnotationNode(PdfAnnotationObject model, PdfPage page) {
        this.model = model;
        this.page = page;
        selectionRect.getStyleClass().add("annotation-selection");
        selectionRect.setManaged(false);
        selectionRect.setVisible(false);
        selectionRect.setMouseTransparent(true);
        getChildren().addAll(content, selectionRect);
    }

    public PdfAnnotationObject getModel() {
        return model;
    }

    /** コントローラが設定したマウス操作の受け口（ハンドル等から参照する用）。 */
    protected final InteractionHandler getInteractionHandler() {
        return handler;
    }

    public final PdfPage getPage() {
        return page;
    }

    /** コントローラからマウス操作の受け口を設定する。 */
    public final void setInteractionHandler(InteractionHandler handler) {
        this.handler = handler;
        setOnMousePressed(e -> forwardPressed(e));
        setOnMouseDragged(e -> forward(e, h -> h.dragged(model, this, e)));
        setOnMouseReleased(e -> forward(e, h -> h.released(model, this, e)));
        setOnMouseClicked(e -> forward(e, h -> h.clicked(model, this, e)));
    }

    private void forwardPressed(MouseEvent e) {
        if (handler != null) {
            handler.pressed(model, this, e);
        }
    }

    private void forward(MouseEvent e, java.util.function.Consumer<InteractionHandler> action) {
        if (handler != null) {
            action.accept(handler);
        }
    }

    /** モデル変更通知の購読を開始する（コントローラが生成直後に呼ぶ）。 */
    public final void attach() {
        model.addChangeListener(changeListener);
    }

    /** 購読を解除し、破棄可能にする。 */
    public final void dispose() {
        model.removeChangeListener(changeListener);
    }

    /** 選択枠の表示を切り替える。 */
    public final void setSelected(boolean selected) {
        selectionRect.setVisible(selected);
        updateSelectionRect();
        onSelectionChanged(selected);
    }

    /** 選択状態の変化フック（サブクラスでハンドル等の表示切替に使う）。 */
    protected void onSelectionChanged(boolean selected) {
    }

    /** モデルの内容から見た目を更新する。 */
    public final void updateView() {
        layoutFromModel();
        updateSelectionRect();
    }

    private void updateSelectionRect() {
        if (!selectionRect.isVisible()) {
            return;
        }
        Bounds b = selectionBounds();
        double margin = selectionMargin();
        selectionRect.setX(b.getMinX() - margin);
        selectionRect.setY(b.getMinY() - margin);
        selectionRect.setWidth(Math.max(4, b.getWidth() + margin * 2));
        selectionRect.setHeight(Math.max(4, b.getHeight() + margin * 2));
    }

    /**
     * 選択矩形・ハンドルの基準となる表示空間の矩形。
     * 既定ではコンテンツの外接矩形。コンテンツが空ならモデルの表示矩形。
     */
    protected Bounds selectionBounds() {
        Bounds b = content.getLayoutBounds();
        if (!b.isEmpty()) {
            return b;
        }
        Rectangle2D d = displayBounds();
        return new javafx.geometry.BoundingBox(d.getMinX(), d.getMinY(),
                d.getWidth(), d.getHeight());
    }

    /** モデルの内容から子ノードを再構築・再配置する。 */
    protected abstract void layoutFromModel();

    /** 表示空間での外接矩形。 */
    protected final Rectangle2D displayBounds() {
        return PageCoordinateMapper.rectToDisplay(model.getBounds(), page);
    }
}
