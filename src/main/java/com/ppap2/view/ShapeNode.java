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

import com.ppap2.model.CircleAnnotation;
import com.ppap2.model.LineAnnotation;
import com.ppap2.model.LineEnding;
import com.ppap2.model.PdfPage;
import com.ppap2.model.SquareAnnotation;
import com.ppap2.service.PageCoordinateMapper;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.Cursor;
import javafx.scene.input.MouseEvent;
import javafx.scene.paint.Color;
import javafx.scene.shape.Ellipse;
import javafx.scene.shape.Line;
import javafx.scene.shape.Rectangle;

/**
 * 図形注釈（Line/Square/Circle）の表示ノード。
 *
 * <p>改修: 四角（Square）・円（Circle）は選択中に4隅へリサイズハンドルを表示し、
 * ハンドルのドラッグでサイズを変更できる（対角をアンカーとして固定、縦横比は自由）。
 * 直線（Line）は選択中に始点・終点へハンドルを表示し、ドラッグで端点を移動できる。</p>
 *
 * <p>改修: 四角は内側を透明な当たり判定矩形、円は内側を透明な当たり判定楕円
 * （いずれも塗りだけ・線なし）で拾う。バウンディングボックス内のクリック・
 * 右クリックで当該オブジェクトを選択できるようにするため。
 * Ctrl+クリックでは選択しない（コントローラで判定）。</p>
 */
public final class ShapeNode extends AnnotationNode {

    /** リサイズハンドル（四角・円=4隅、直線=始点・終点の2つ）。 */
    private final Map<ResizeHandle, Rectangle> handles = new EnumMap<>(ResizeHandle.class);

    /** 内側の当たり判定用の透明ノード（四角=矩形、円=楕円。Line では null）。 */
    private final javafx.scene.shape.Shape interiorHitArea;

    public ShapeNode(com.ppap2.model.ShapeAnnotation model, PdfPage page) {
        super(model, page);
        if (model instanceof SquareAnnotation) {
            Rectangle hit = new Rectangle();
            hit.setFill(javafx.scene.paint.Color.TRANSPARENT);
            hit.setStroke(null);
            interiorHitArea = hit;
        } else if (model instanceof CircleAnnotation) {
            Ellipse hit = new Ellipse();
            hit.setFill(javafx.scene.paint.Color.TRANSPARENT);
            hit.setStroke(null);
            interiorHitArea = hit;
        } else {
            interiorHitArea = null;
        }
        if (model instanceof LineAnnotation) {
            // 直線は始点 (TOP_LEFT)・終点 (BOTTOM_RIGHT) の2ハンドルのみ。
            // カーソルは四隅リサイズではなく移動を示す。
            createHandle(ResizeHandle.TOP_LEFT, Cursor.MOVE);
            createHandle(ResizeHandle.BOTTOM_RIGHT, Cursor.MOVE);
        } else if (interiorHitArea != null) {
            for (ResizeHandle position : ResizeHandle.values()) {
                createHandle(position, position.cursor());
            }
        }
        updateView();
    }

    /** リサイズハンドルを1つ生成する（プレス時にコントローラへ横流しする）。 */
    private void createHandle(ResizeHandle position, Cursor cursor) {
        Rectangle handle = new Rectangle(HANDLE_SIZE, HANDLE_SIZE);
        handle.getStyleClass().add("resize-handle");
        handle.setCursor(cursor);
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
                // 内側の当たり判定（透明な塗り・下層）。枠線より下に置くことで、
                // 枠線上のクリックは枠線矩形、内側のクリックはこの矩形が拾う。
                Rectangle hit = (Rectangle) interiorHitArea;
                hit.setX(d.getMinX());
                hit.setY(d.getMinY());
                hit.setWidth(d.getWidth());
                hit.setHeight(d.getHeight());
                content.getChildren().add(hit);
                Rectangle rect = new Rectangle(d.getMinX(), d.getMinY(),
                        d.getWidth(), d.getHeight());
                rect.setFill(null);
                rect.setStroke(shape.getColor());
                rect.setStrokeWidth(Math.max(0.4, shape.getStrokeWidth()));
                content.getChildren().add(rect);
                // 4隅にリサイズハンドルを配置（中心を角に合わせる）
                for (Map.Entry<ResizeHandle, Rectangle> entry : handles.entrySet()) {
                    ResizeHandle position = entry.getKey();
                    Rectangle handle = entry.getValue();
                    boolean left = position == ResizeHandle.TOP_LEFT
                            || position == ResizeHandle.BOTTOM_LEFT;
                    boolean top = position == ResizeHandle.TOP_LEFT
                            || position == ResizeHandle.TOP_RIGHT;
                    handle.setX((left ? d.getMinX() : d.getMaxX()) - HANDLE_SIZE / 2);
                    handle.setY((top ? d.getMinY() : d.getMaxY()) - HANDLE_SIZE / 2);
                    content.getChildren().add(handle);
                }
            }
            case CircleAnnotation circle -> {
                Rectangle2D d = displayBounds();
                // 改修: Acrobat Reader の Circle と同じく /Rect から 1pt 内側に楕円を描き、
                // 塗りつぶし色（null = カラーなし）があれば楕円を塗りつぶす
                double inset = CircleAnnotation.appearanceInset(d.getWidth(), d.getHeight());
                double rx = Math.max(0.01, d.getWidth() / 2 - inset);
                double ry = Math.max(0.01, d.getHeight() / 2 - inset);
                // 内側の当たり判定（透明な塗り・下層）。円弧より下に置くことで、
                // 円弧上のクリックは円弧ノード、内側のクリックはこの楕円が拾う。
                Ellipse hit = (Ellipse) interiorHitArea;
                hit.setCenterX(d.getMinX() + d.getWidth() / 2);
                hit.setCenterY(d.getMinY() + d.getHeight() / 2);
                hit.setRadiusX(d.getWidth() / 2);
                hit.setRadiusY(d.getHeight() / 2);
                content.getChildren().add(hit);
                Ellipse ellipse = new Ellipse(d.getMinX() + d.getWidth() / 2,
                        d.getMinY() + d.getHeight() / 2, rx, ry);
                ellipse.setFill(circle.getFillColor());
                ellipse.setStroke(shape.getColor());
                ellipse.setStrokeWidth(Math.max(0.1, shape.getStrokeWidth()));
                content.getChildren().add(ellipse);
                // 4隅にリサイズハンドルを配置（中心を角に合わせる）
                for (Map.Entry<ResizeHandle, Rectangle> entry : handles.entrySet()) {
                    ResizeHandle position = entry.getKey();
                    Rectangle handle = entry.getValue();
                    boolean left = position == ResizeHandle.TOP_LEFT
                            || position == ResizeHandle.BOTTOM_LEFT;
                    boolean top = position == ResizeHandle.TOP_LEFT
                            || position == ResizeHandle.TOP_RIGHT;
                    handle.setX((left ? d.getMinX() : d.getMaxX()) - HANDLE_SIZE / 2);
                    handle.setY((top ? d.getMinY() : d.getMaxY()) - HANDLE_SIZE / 2);
                    content.getChildren().add(handle);
                }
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
        double lineWidth = LineAnnotation.effectiveStrokeWidth(line.getStrokeWidth());
        // 矢印の場合は本体線をパス先端までに短縮し、矢じりからはみ出さないようにする
        Point2D lineStart = trimToward(e, s,
                LineAnnotation.lineTrim(line.getStartEnding(), line.getStrokeWidth()));
        Point2D lineEnd = trimToward(s, e,
                LineAnnotation.lineTrim(line.getEndEnding(), line.getStrokeWidth()));
        Line node = new Line(lineStart.getX(), lineStart.getY(),
                lineEnd.getX(), lineEnd.getY());
        node.setStroke(line.getColor());
        node.setStrokeWidth(lineWidth);
        content.getChildren().add(node);
        // 始点・終点にリサイズハンドルを配置（中心を端点に合わせる）
        // 四角・円・突き合わせ・ひし形はエンディングが線端の中心にあるため、
        // ハンドルを線端より外側（ハンドル幅分）へずらして重なりを避ける
        Point2D startHandlePos = handlePosition(s, e, line.getStartEnding());
        Point2D endHandlePos = handlePosition(e, s, line.getEndEnding());
        Rectangle startHandle = handles.get(ResizeHandle.TOP_LEFT);
        Rectangle endHandle = handles.get(ResizeHandle.BOTTOM_RIGHT);
        if (startHandle != null) {
            startHandle.setX(startHandlePos.getX() - HANDLE_SIZE / 2);
            startHandle.setY(startHandlePos.getY() - HANDLE_SIZE / 2);
            content.getChildren().add(startHandle);
        }
        if (endHandle != null) {
            endHandle.setX(endHandlePos.getX() - HANDLE_SIZE / 2);
            endHandle.setY(endHandlePos.getY() - HANDLE_SIZE / 2);
            content.getChildren().add(endHandle);
        }

        addEnding(line.getStartEnding(), e, s, line, lineWidth);
        addEnding(line.getEndEnding(), s, e, line, lineWidth);
    }

    /**
     * ラインエンディングが線端中心の図形（四角・円・突き合わせ・ひし形）の場合、
     * ハンドル位置を線端から外側へハンドル幅（{@link #HANDLE_SIZE}）だけ移動する。
     */
    private static Point2D handlePosition(Point2D tip, Point2D other, LineEnding ending) {
        if (ending != LineEnding.SQUARE && ending != LineEnding.CIRCLE
                && ending != LineEnding.BUTT && ending != LineEnding.DIAMOND) {
            return tip;
        }
        Point2D outward = tip.subtract(other);
        double length = outward.magnitude();
        if (length <= 0) {
            return tip;
        }
        return tip.add(outward.multiply(HANDLE_SIZE / length));
    }

    /** 線端を from 方向へ trim だけ短縮した点を返す（長さの半分まで）。 */
    private static Point2D trimToward(Point2D from, Point2D tip, double trim) {
        Point2D back = from.subtract(tip);
        double length = back.magnitude();
        if (length <= 0 || trim <= 0) {
            return tip;
        }
        double applied = Math.min(trim, length / 2);
        return tip.add(back.multiply(applied / length));
    }

    /** 線端のエンディング（Acrobat の形状）を追加する。from は線のもう一方の端。 */
    private void addEnding(LineEnding ending, Point2D from, Point2D tip,
            LineAnnotation line, double lineWidth) {
        if (ending.isNone()) {
            return;
        }
        Color color = line.getColor();
        float strokeWidth = line.getStrokeWidth();
        switch (ending) {
            case CLOSED_ARROW -> {
                LineAnnotation.ArrowHead head = LineAnnotation.arrowHead(
                        from, tip, strokeWidth);
                javafx.scene.shape.Polygon polygon = new javafx.scene.shape.Polygon(
                        head.tip().getX(), head.tip().getY(),
                        head.left().getX(), head.left().getY(),
                        head.right().getX(), head.right().getY());
                polygon.setFill(color);
                polygon.setStroke(color);
                polygon.setStrokeWidth(lineWidth);
                polygon.setStrokeLineJoin(javafx.scene.shape.StrokeLineJoin.MITER);
                content.getChildren().add(polygon);
            }
            case OPEN_ARROW -> {
                LineAnnotation.ArrowHead head = LineAnnotation.arrowHead(
                        from, tip, strokeWidth);
                javafx.scene.shape.Polyline polyline = new javafx.scene.shape.Polyline(
                        head.left().getX(), head.left().getY(),
                        head.tip().getX(), head.tip().getY(),
                        head.right().getX(), head.right().getY());
                polyline.setFill(null);
                polyline.setStroke(color);
                polyline.setStrokeWidth(lineWidth);
                polyline.setStrokeLineJoin(javafx.scene.shape.StrokeLineJoin.MITER);
                content.getChildren().add(polyline);
            }
            case SQUARE -> {
                double radius = LineAnnotation.endingRadius(strokeWidth);
                Rectangle rectangle = new Rectangle(tip.getX() - radius,
                        tip.getY() - radius, radius * 2, radius * 2);
                rectangle.setFill(color);
                rectangle.setStroke(color);
                rectangle.setStrokeWidth(lineWidth);
                content.getChildren().add(rectangle);
            }
            case CIRCLE -> {
                javafx.scene.shape.Circle circle = new javafx.scene.shape.Circle(
                        tip.getX(), tip.getY(), LineAnnotation.endingRadius(strokeWidth));
                circle.setFill(color);
                circle.setStroke(color);
                circle.setStrokeWidth(lineWidth);
                content.getChildren().add(circle);
            }
            case DIAMOND -> {
                double radius = LineAnnotation.endingRadius(strokeWidth);
                javafx.scene.shape.Polygon diamond = new javafx.scene.shape.Polygon(
                        tip.getX(), tip.getY() + radius,
                        tip.getX() + radius, tip.getY(),
                        tip.getX(), tip.getY() - radius,
                        tip.getX() - radius, tip.getY());
                diamond.setFill(color);
                diamond.setStroke(color);
                diamond.setStrokeWidth(lineWidth);
                diamond.setStrokeLineJoin(javafx.scene.shape.StrokeLineJoin.MITER);
                content.getChildren().add(diamond);
            }
            case BUTT -> {
                Point2D[] ends = LineAnnotation.buttEndpoints(from, tip, strokeWidth);
                Line bar = new Line(ends[0].getX(), ends[0].getY(),
                        ends[1].getX(), ends[1].getY());
                bar.setStroke(color);
                bar.setStrokeWidth(lineWidth);
                content.getChildren().add(bar);
            }
            default -> {
            }
        }
    }

    /** 選択中のみハンドルを表示・操作可能にする（四角・円のみ。Line は空）。 */
    @Override
    protected void onSelectionChanged(boolean selected) {
        for (Rectangle handle : handles.values()) {
            handle.setVisible(selected);
            handle.setMouseTransparent(!selected);
        }
    }

    /** マウスイベントのターゲットが四角・円の内側（輪郭線以外）の当たり判定か。 */
    public boolean isInteriorHit(Object eventTarget) {
        return eventTarget == interiorHitArea;
    }
}
