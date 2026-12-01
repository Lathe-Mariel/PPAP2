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

import java.util.EnumMap;
import java.util.Map;

import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.PdfPage;
import com.ppap2.service.PageCoordinateMapper;

import javafx.geometry.Rectangle2D;
import javafx.scene.Cursor;
import javafx.scene.effect.BlendMode;
import javafx.scene.input.MouseEvent;
import javafx.scene.paint.Color;
import javafx.scene.shape.ClosePath;
import javafx.scene.shape.FillRule;
import javafx.scene.shape.LineTo;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;
import javafx.scene.shape.Rectangle;

/**
 * ハイライト（Subtype=Highlight）。行矩形群を半透明で塗る。移動不可（仕様8）。
 *
 * <p>改修: Acrobat と同じ見た目にするため、行矩形群を1つのパスとして塗る。
 * 色は不透明で描き、パス全体に不透明度（/CA）を適用したうえで下のページと
 * Multiply 合成する。これにより地色・文字が透けて見え、矩形同士が重なったり
 * 接したりしても二重に暗くならず継ぎ目も出ない（Acrobat の appearance と
 * 同じ「1つの塗りパス + 透過 + Multiply」の表現）。</p>
 *
 * <p>改修: 選択中は左右端に長さ変更用のハンドルを表示し、ドラッグで
 * ハイライトの長さ（横方向のサイズ）を変更できる。上下方向は変更不可。</p>
 */
public final class HighlightNode extends AnnotationNode {

    /** 行矩形群を表す1つの塗りパス。 */
    private final Path quadsPath = new Path();

    /** 長さ変更ハンドル（左端=TOP_LEFT、右端=BOTTOM_RIGHT）。 */
    private final Map<ResizeHandle, Rectangle> handles = new EnumMap<>(ResizeHandle.class);

    public HighlightNode(HighlightAnnotation model, PdfPage page) {
        super(model, page);
        quadsPath.setFillRule(FillRule.NON_ZERO);
        // 改修: 外枠なし（塗りのみ）
        quadsPath.setStroke(null);
        quadsPath.setBlendMode(BlendMode.MULTIPLY);
        content.getChildren().add(quadsPath);
        createHandle(ResizeHandle.TOP_LEFT);
        createHandle(ResizeHandle.BOTTOM_RIGHT);
        updateView();
    }

    @Override
    public HighlightAnnotation getModel() {
        return (HighlightAnnotation) super.getModel();
    }

    /** 長さ変更ハンドルを1つ生成する（プレス時にコントローラへ横流しする）。 */
    private void createHandle(ResizeHandle position) {
        Rectangle handle = new Rectangle(HANDLE_SIZE, HANDLE_SIZE);
        handle.getStyleClass().add("resize-handle");
        handle.setCursor(Cursor.H_RESIZE);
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

    @Override
    protected void layoutFromModel() {
        HighlightAnnotation highlight = getModel();
        Color color = highlight.getColor();
        // パス側で不透明度を掛けるため、塗りは不透明色にする
        quadsPath.setFill(Color.color(color.getRed(), color.getGreen(), color.getBlue()));
        quadsPath.setOpacity(color.getOpacity());
        quadsPath.getElements().clear();
        for (Rectangle2D q : highlight.getQuads()) {
            Rectangle2D d = PageCoordinateMapper.rectToDisplay(q, page);
            double minX = d.getMinX();
            double minY = d.getMinY();
            double maxX = minX + Math.max(1, d.getWidth());
            double maxY = minY + Math.max(1, d.getHeight());
            quadsPath.getElements().addAll(
                    new MoveTo(minX, minY),
                    new LineTo(maxX, minY),
                    new LineTo(maxX, maxY),
                    new LineTo(minX, maxY),
                    new ClosePath());
        }
        // 左右端の縦中央へハンドルを配置（中心を端に合わせる）
        Rectangle2D bounds = displayBounds();
        double centerY = bounds.getMinY() + bounds.getHeight() / 2;
        positionHandle(handles.get(ResizeHandle.TOP_LEFT), bounds.getMinX(), centerY);
        positionHandle(handles.get(ResizeHandle.BOTTOM_RIGHT), bounds.getMaxX(), centerY);
    }

    private static void positionHandle(Rectangle handle, double x, double y) {
        if (handle == null) {
            return;
        }
        handle.setX(x - HANDLE_SIZE / 2);
        handle.setY(y - HANDLE_SIZE / 2);
    }

    /** 選択中のみ長さ変更ハンドルを表示・操作可能にする。 */
    @Override
    protected void onSelectionChanged(boolean selected) {
        for (Rectangle handle : handles.values()) {
            handle.setVisible(selected);
            handle.setMouseTransparent(!selected);
        }
    }
}
