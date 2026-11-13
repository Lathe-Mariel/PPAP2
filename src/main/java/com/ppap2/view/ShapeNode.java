package com.ppap2.view;

import java.util.EnumMap;
import java.util.Map;

import com.ppap2.model.ArrowStyle;
import com.ppap2.model.CircleAnnotation;
import com.ppap2.model.LineAnnotation;
import com.ppap2.model.PdfPage;
import com.ppap2.model.SquareAnnotation;
import com.ppap2.service.PageCoordinateMapper;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.Cursor;
import javafx.scene.input.MouseEvent;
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
                // 内側の当たり判定（透明な塗り・下層）。円弧より下に置くことで、
                // 円弧上のクリックは円弧ノード、内側のクリックはこの楕円が拾う。
                Ellipse hit = (Ellipse) interiorHitArea;
                hit.setCenterX(d.getMinX() + d.getWidth() / 2);
                hit.setCenterY(d.getMinY() + d.getHeight() / 2);
                hit.setRadiusX(d.getWidth() / 2);
                hit.setRadiusY(d.getHeight() / 2);
                content.getChildren().add(hit);
                Ellipse ellipse = new Ellipse(d.getMinX() + d.getWidth() / 2,
                        d.getMinY() + d.getHeight() / 2,
                        d.getWidth() / 2, d.getHeight() / 2);
                ellipse.setFill(null);
                ellipse.setStroke(shape.getColor());
                ellipse.setStrokeWidth(Math.max(0.4, shape.getStrokeWidth()));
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
        ArrowStyle style = line.getArrowStyle();
        double size = Math.max(8, line.getStrokeWidth() * 3);
        // 矢じり（▲）の底辺中央まで線端を短縮する（矢先から線がはみ出すのを防ぐ）。
        // ハンドルは true の端点に置くため、短縮は描画線のみに適用する。
        Point2D lineStart = s;
        Point2D lineEnd = e;
        if (style == ArrowStyle.START_ARROW || style == ArrowStyle.BOTH_ARROW) {
            lineStart = trimToArrowBase(e, s, size);
        }
        if (style == ArrowStyle.END_ARROW || style == ArrowStyle.BOTH_ARROW) {
            lineEnd = trimToArrowBase(s, e, size);
        }
        Line node = new Line(lineStart.getX(), lineStart.getY(),
                lineEnd.getX(), lineEnd.getY());
        node.setStroke(line.getColor());
        node.setStrokeWidth(Math.max(0.4, line.getStrokeWidth()));
        content.getChildren().add(node);
        // 始点・終点にリサイズハンドルを配置（中心を端点に合わせる）
        Rectangle startHandle = handles.get(ResizeHandle.TOP_LEFT);
        Rectangle endHandle = handles.get(ResizeHandle.BOTTOM_RIGHT);
        if (startHandle != null) {
            startHandle.setX(s.getX() - HANDLE_SIZE / 2);
            startHandle.setY(s.getY() - HANDLE_SIZE / 2);
            content.getChildren().add(startHandle);
        }
        if (endHandle != null) {
            endHandle.setX(e.getX() - HANDLE_SIZE / 2);
            endHandle.setY(e.getY() - HANDLE_SIZE / 2);
            content.getChildren().add(endHandle);
        }

        if (style == ArrowStyle.START_ARROW || style == ArrowStyle.BOTH_ARROW) {
            content.getChildren().add(arrowHead(e, s, size, line));
        }
        if (style == ArrowStyle.END_ARROW || style == ArrowStyle.BOTH_ARROW) {
            content.getChildren().add(arrowHead(s, e, size, line));
        }
    }

    /** tip を矢じりの先端として、線端を矢じりの底辺中央（tip から size 手前）へ短縮する。 */
    private static Point2D trimToArrowBase(Point2D from, Point2D tip, double size) {
        Point2D back = from.subtract(tip);
        double length = back.magnitude();
        if (length <= 0) {
            return tip;
        }
        // 線長が矢じりより短い場合は半分まで（長さ0・反転を防ぐ）
        double trim = Math.min(size, length / 2);
        return tip.add(back.multiply(trim / length));
    }

    /** 矢先（▲=塗り潰し三角形）。tip が先端、from が線のもう一方の端。 */
    private javafx.scene.Node arrowHead(Point2D from, Point2D tip, double size,
            LineAnnotation line) {
        Point2D dir = from.subtract(tip).normalize().multiply(size);
        Point2D left = tip.add(rotate(dir, Math.toRadians(28)));
        Point2D right = tip.add(rotate(dir, Math.toRadians(-28)));
        javafx.scene.shape.Polygon head = new javafx.scene.shape.Polygon(
                tip.getX(), tip.getY(),
                left.getX(), left.getY(),
                right.getX(), right.getY());
        head.setFill(line.getColor());
        return head;
    }

    private static Point2D rotate(Point2D v, double rad) {
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        return new Point2D(v.getX() * cos - v.getY() * sin, v.getX() * sin + v.getY() * cos);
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
