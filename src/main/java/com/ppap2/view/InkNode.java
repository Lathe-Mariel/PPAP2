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

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;

import com.ppap2.adapter.UnsupportedAppearanceRenderer;
import com.ppap2.model.InkAnnotation;
import com.ppap2.model.InkPoint;
import com.ppap2.model.InkStroke;
import com.ppap2.model.PdfDocument;
import com.ppap2.model.PdfPage;
import com.ppap2.service.PageCoordinateMapper;

import javafx.geometry.Rectangle2D;
import javafx.scene.effect.BlendMode;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseEvent;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.scene.shape.StrokeType;

/**
 * 手書き注釈（Subtype=Ink）の表示ノード。
 *
 * <p>他ツール（iPad版 Acrobat 等）が作った Ink は、/AP（外観ストリーム）に
 * 線幅だけでは再現できない形（塗りつぶしポリゴン等）を保存していることがある。
 * Acrobat はその保存済み外観を描画するため、PPAP2 が InkList から自前で描くと
 * 同じ PDF でも見た目が変わってしまう（test2/A.pdf の1ページ目が実例）。
 * そのため未編集の注釈は保存済み外観をラスタライズして表示し、PPAP2 で
 * 編集した注釈（外観が古くなる）だけ InkList からベクター描画する。</p>
 */
public final class InkNode extends AnnotationNode {

    /** 保存済み外観の描画器（ノード再生成でもラスタライズ結果を共有する）。 */
    private static final UnsupportedAppearanceRenderer APPEARANCE_RENDERER =
            new UnsupportedAppearanceRenderer();

    private final List<Path> paths = new ArrayList<>();
    private final ImageView appearanceView = new ImageView();
    /** 選択中のリサイズハンドル（4隅・改修）。 */
    private final Map<ResizeHandle, Rectangle> handles = new EnumMap<>(ResizeHandle.class);
    /** 保存済み外観を表示中か（false ならベクター描画）。 */
    private boolean showingAppearance;

    public InkNode(InkAnnotation model, PdfPage page) {
        super(model, page);
        appearanceView.setPreserveRatio(false);
        appearanceView.setVisible(false);
        content.getChildren().add(appearanceView);
        createResizeHandles();
        updateView();
    }

    /** 4隅のリサイズハンドルを生成する（改修）。プレス時にコントローラへ横流しする。 */
    private void createResizeHandles() {
        for (ResizeHandle position : ResizeHandle.values()) {
            Rectangle handle = new Rectangle(HANDLE_SIZE, HANDLE_SIZE);
            handle.getStyleClass().add("resize-handle");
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
        // 改修: Acrobat のハイライト色ペンは appearance を Multiply 合成で描く。
        // 保存済み外観を通常合成（SRC_OVER）で重ねると不透明な色で下の文字が
        // 隠れてしまうため、appearance の /BM に合わせて表示側でも合成する。
        BlendMode blendMode = ink.isMultiplyBlend() ? BlendMode.MULTIPLY : BlendMode.SRC_OVER;
        appearanceView.setBlendMode(blendMode);
        Rectangle2D display = displayBounds();
        showingAppearance = !ink.isDirty() && loadAppearance(ink);
        appearanceView.setVisible(showingAppearance);
        if (showingAppearance) {
            placeAppearance(ink);
            layoutHandles(display);
            return;
        }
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
            // 外観を生成する場合の Acrobat は「1 J 1 j」（丸い線端・丸い結合）。
            // 線端・角を丸くしないと、とくに太いストロークで輪郭が角ばる。
            path.setStrokeLineCap(StrokeLineCap.ROUND);
            path.setStrokeLineJoin(StrokeLineJoin.ROUND);
            path.setFill(null);
            path.setOpacity(ink.getOpacity());
            // ベクター描画（編集中）も Acrobat と同じ合成モードにする
            path.setBlendMode(blendMode);
            paths.add(path);
        }
        content.getChildren().addAll(0, paths);
        layoutHandles(display);
    }

    /** 4隅のハンドルを表示空間の外接矩形へ配置する（中心を角に合わせる・改修）。 */
    private void layoutHandles(Rectangle2D display) {
        for (Map.Entry<ResizeHandle, Rectangle> entry : handles.entrySet()) {
            ResizeHandle position = entry.getKey();
            Rectangle handle = entry.getValue();
            boolean left = position == ResizeHandle.TOP_LEFT
                    || position == ResizeHandle.BOTTOM_LEFT;
            boolean top = position == ResizeHandle.TOP_LEFT
                    || position == ResizeHandle.TOP_RIGHT;
            handle.setX((left ? display.getMinX() : display.getMaxX())
                    - HANDLE_SIZE / 2);
            handle.setY((top ? display.getMinY() : display.getMaxY())
                    - HANDLE_SIZE / 2);
        }
    }

    /** 選択中のみリサイズハンドルを表示・操作可能にする（改修）。 */
    @Override
    protected void onSelectionChanged(boolean selected) {
        for (Rectangle handle : handles.values()) {
            handle.setVisible(selected);
            handle.setMouseTransparent(!selected);
        }
    }

    /** 元 annotation の保存済み外観をラスタライズして ImageView に設定する。 */
    private boolean loadAppearance(InkAnnotation ink) {
        PDAnnotation original = ink.getOriginal().orElse(null);
        if (original == null) {
            return false;
        }
        Image image;
        // 元文書のオブジェクトを読み取るため、ページ描画と同じ読み取り排他に従う
        PdfDocument owner = page.getOwner();
        if (owner != null) {
            owner.getLock().readLock().lock();
            try {
                image = APPEARANCE_RENDERER.render(original, page.getRotation());
            } finally {
                owner.getLock().readLock().unlock();
            }
        } else {
            image = APPEARANCE_RENDERER.render(original, page.getRotation());
        }
        if (image == null) {
            return false;
        }
        appearanceView.setImage(image);
        return true;
    }

    /** 外観画像（/Rect 全体）を表示空間の /Rect に合わせて配置する。 */
    private void placeAppearance(InkAnnotation ink) {
        PDRectangle rect = ink.getOriginal()
                .map(PDAnnotation::getRectangle)
                .orElse(null);
        if (rect == null || rect.getWidth() <= 0 || rect.getHeight() <= 0) {
            return;
        }
        Rectangle2D d = PageCoordinateMapper.rectToDisplay(
                new Rectangle2D(rect.getLowerLeftX(), rect.getLowerLeftY(),
                        rect.getWidth(), rect.getHeight()),
                page);
        appearanceView.setX(d.getMinX());
        appearanceView.setY(d.getMinY());
        appearanceView.setFitWidth(Math.max(1, d.getWidth()));
        appearanceView.setFitHeight(Math.max(1, d.getHeight()));
    }
}
