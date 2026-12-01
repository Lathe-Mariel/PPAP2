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

package com.ppap2.model;

import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/** 直線・取消線・リーダー線・矢印（Subtype=Line）。 */
public final class LineAnnotation extends ShapeAnnotation {

    /** 矢じりの半幅（線幅に対する倍率）。Acrobat の ClosedArrow に合わせる。 */
    private static final double ARROW_HALF_WIDTH_FACTOR = 4.5;
    /** 矢じりの半開き角（30°）。Acrobat の ClosedArrow は 60°（半角30°）。 */
    private static final double ARROW_HALF_ANGLE = Math.toRadians(30);

    private Point2D start;
    private Point2D end;
    /** 始点のラインエンディング。 */
    private LineEnding startEnding;
    /** 終点のラインエンディング。 */
    private LineEnding endEnding;

    public LineAnnotation(PDAnnotation original, Point2D start, Point2D end, Color color,
            float strokeWidth, LineEnding startEnding, LineEnding endEnding) {
        this(original, start, end, color, strokeWidth, startEnding, endEnding, 1.0);
    }

    public LineAnnotation(PDAnnotation original, Point2D start, Point2D end, Color color,
            float strokeWidth, LineEnding startEnding, LineEnding endEnding, double opacity) {
        super(original, boundsOf(start, end, strokeWidth,
                normalize(startEnding), normalize(endEnding)), color, strokeWidth, opacity);
        this.start = start;
        this.end = end;
        this.startEnding = normalize(startEnding);
        this.endEnding = normalize(endEnding);
    }

    public LineAnnotation(Point2D start, Point2D end, Color color, float strokeWidth,
            LineEnding startEnding, LineEnding endEnding) {
        this(null, start, end, color, strokeWidth, startEnding, endEnding);
    }

    private static LineEnding normalize(LineEnding ending) {
        return ending == null ? LineEnding.NONE : ending;
    }

    @Override
    public String getSubtype() {
        return "Line";
    }

    public Point2D getStart() {
        return start;
    }

    public Point2D getEnd() {
        return end;
    }

    public LineEnding getStartEnding() {
        return startEnding;
    }

    public LineEnding getEndEnding() {
        return endEnding;
    }

    public void setStartEnding(LineEnding ending) {
        setEndings(ending, endEnding);
    }

    public void setEndEnding(LineEnding ending) {
        setEndings(startEnding, ending);
    }

    /** 始点・終点のラインエンディングをまとめて設定し、外接矩形も更新する。 */
    public void setEndings(LineEnding newStartEnding, LineEnding newEndEnding) {
        this.startEnding = normalize(newStartEnding);
        this.endEnding = normalize(newEndEnding);
        setBounds(boundsOf(start, end, getStrokeWidth(),
                startEnding, endEnding));
    }

    /** 線幅の変更に合わせて外接矩形も再計算する（エンディングの大きさが変わるため）。 */
    @Override
    public void setStrokeWidth(float strokeWidth) {
        super.setStrokeWidth(strokeWidth);
        setBounds(boundsOf(start, end, getStrokeWidth(), startEnding, endEnding));
    }

    /** 始点・終点を設定する。 */
    public void setEndpoints(Point2D newStart, Point2D newEnd) {
        this.start = newStart;
        this.end = newEnd;
        setBounds(boundsOf(newStart, newEnd, getStrokeWidth(), startEnding, endEnding));
    }

    /** 中点を中心に回転する（Selectツールの回転編集）。 */
    public void rotate(double angleDegrees) {
        Point2D center = start.midpoint(end);
        double rad = Math.toRadians(angleDegrees);
        Point2D newStart = rotateAround(start, center, rad);
        Point2D newEnd = rotateAround(end, center, rad);
        setEndpoints(newStart, newEnd);
    }

    @Override
    public void translate(double dx, double dy) {
        setEndpoints(start.add(dx, dy), end.add(dx, dy));
    }

    private static Point2D rotateAround(Point2D p, Point2D center, double rad) {
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        double px = p.getX() - center.getX();
        double py = p.getY() - center.getY();
        // PDFユーザー空間はY上向きのため反時計回り
        return new Point2D(center.getX() + px * cos - py * sin,
                center.getY() + px * sin + py * cos);
    }

    @Override
    protected PdfAnnotationObject copyInternal() {
        return new LineAnnotation(null, start, end, getColor(), getStrokeWidth(),
                startEnding, endEnding, getOpacity());
    }

    @Override
    public boolean sameState(PdfAnnotationObject other) {
        if (!super.sameState(other)) {
            return false;
        }
        LineAnnotation line = (LineAnnotation) other;
        return samePoint(start, line.start) && samePoint(end, line.end)
                && startEnding == line.startEnding && endEnding == line.endEnding;
    }

    private static boolean samePoint(Point2D a, Point2D b) {
        if (a == b) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        return same(a.getX(), b.getX()) && same(a.getY(), b.getY());
    }

    /**
     * 旧バージョンが矢印に付けた、矢じりを含まない外接矩形か（修復判定用）。
     *
     * <p>旧バージョンは線分±線幅だけで /Rect を作っていたため、横向きの線では
     * 矢じりの上下が BBox からはみ出し、Acrobat で欠けて見えた。この形の
     * 外接矩形を持つ保存済みファイルを保存時に再生成するために使う。</p>
     */
    public boolean isLegacyArrowBounds(Rectangle2D rect) {
        if (rect == null || (startEnding.isNone() && endEnding.isNone())) {
            return false;
        }
        return sameBounds(rect, legacyBoundsOf(start, end, getStrokeWidth()));
    }

    /**
     * 前バージョン（矢じりのBBox欠けは修正済み・Acrobat形状対応前）のPPAP2が付けた
     * 外接矩形か。旧形状（長さ max(8, 線幅×3)・半角28°）の矢じりを含む
     * 保存済みファイルを、保存時に新しい形状へ再生成するために使う。
     */
    public boolean isPreviousArrowBounds(Rectangle2D rect) {
        if (rect == null || (startEnding.isNone() && endEnding.isNone())) {
            return false;
        }
        return sameBounds(rect, previousBoundsOf(start, end, getStrokeWidth(),
                startEnding, endEnding));
    }

    private static boolean sameBounds(Rectangle2D a, Rectangle2D b) {
        return Math.abs(a.getMinX() - b.getMinX()) < 0.05
                && Math.abs(a.getMinY() - b.getMinY()) < 0.05
                && Math.abs(a.getWidth() - b.getWidth()) < 0.05
                && Math.abs(a.getHeight() - b.getHeight()) < 0.05;
    }

    // ------------------------------------------------------------ geometry

    /** 描画に使う実効線幅。細すぎる線でも形状が潰れないよう最小 0.3pt。 */
    public static float effectiveStrokeWidth(float strokeWidth) {
        return Math.max(0.3f, strokeWidth);
    }

    /** 四角・円・ひし形・突き合わせの大きさ（中心からの半径）。 */
    public static double endingRadius(float strokeWidth) {
        return Math.max(3.0, strokeWidth * 3.0);
    }

    /** 矢じりの長さ（線端から底辺中央まで）。 */
    private static double arrowLength(float strokeWidth) {
        return effectiveStrokeWidth(strokeWidth) * ARROW_HALF_WIDTH_FACTOR
                / Math.tan(ARROW_HALF_ANGLE);
    }

    /** 線端から矢じりのパス先端までの内側オフセット（線幅）。 */
    private static double arrowTipInset(float strokeWidth) {
        return effectiveStrokeWidth(strokeWidth);
    }

    /**
     * 本体線を線端から内側へ短縮する距離。
     * 矢印はパス先端（線端から線幅分内側）までとし、矢じりから線分が
     * はみ出さないようにする。その他のエンディングは短縮しない。
     */
    public static double lineTrim(LineEnding ending, float strokeWidth) {
        return ending != null && ending.isArrow() ? arrowTipInset(strokeWidth) : 0;
    }

    /**
     * 矢じりのパス頂点（Acrobat の ClosedArrow / OpenArrow と同じ形状）。
     *
     * @param from 線のもう一方の端（矢じりの向きを決める）
     * @param tip 線端（表示上の矢じりの先端）
     * @return パス先端（線端から線幅分内側）と底辺の左右頂点
     */
    public static ArrowHead arrowHead(Point2D from, Point2D tip, float strokeWidth) {
        Point2D back = from.subtract(tip);
        double length = back.magnitude();
        if (length <= 0) {
            return new ArrowHead(tip, tip, tip);
        }
        Point2D dir = back.multiply(1.0 / length); // tip → from 方向
        Point2D pathTip = tip.add(dir.multiply(arrowTipInset(strokeWidth)));
        Point2D baseMid = pathTip.add(dir.multiply(arrowLength(strokeWidth)));
        Point2D perp = new Point2D(-dir.getY(), dir.getX());
        double halfWidth = effectiveStrokeWidth(strokeWidth) * ARROW_HALF_WIDTH_FACTOR;
        return new ArrowHead(pathTip,
                baseMid.add(perp.multiply(halfWidth)),
                baseMid.subtract(perp.multiply(halfWidth)));
    }

    /** 矢じりのパス頂点。tip はパス先端、left/right は底辺の両端。 */
    public record ArrowHead(Point2D tip, Point2D left, Point2D right) {
    }

    /** 突き合わせ（Butt）の垂直線分の両端。from は線のもう一方の端。 */
    public static Point2D[] buttEndpoints(Point2D from, Point2D tip, float strokeWidth) {
        Point2D back = from.subtract(tip);
        double length = back.magnitude();
        if (length <= 0) {
            return new Point2D[]{tip, tip};
        }
        double dx = back.getX() / length;
        double dy = back.getY() / length;
        double r = endingRadius(strokeWidth);
        return new Point2D[]{
                new Point2D(tip.getX() - dy * r, tip.getY() + dx * r),
                new Point2D(tip.getX() + dy * r, tip.getY() - dx * r)};
    }

    /** 四角形・円形・ひし形の外接矩形（中心=線端）。 */
    public static Rectangle2D radialEndingBounds(Point2D tip, float strokeWidth) {
        double r = endingRadius(strokeWidth);
        return new Rectangle2D(tip.getX() - r, tip.getY() - r, r * 2, r * 2);
    }

    /** エンディングのパス外接矩形（ストローク幅は含まない）。 */
    private static Rectangle2D endingPathBounds(LineEnding ending, Point2D from, Point2D tip,
            float strokeWidth) {
        return switch (ending) {
            case NONE -> new Rectangle2D(tip.getX(), tip.getY(), 0, 0);
            case CLOSED_ARROW, OPEN_ARROW -> {
                ArrowHead head = arrowHead(from, tip, strokeWidth);
                yield union(
                        new Rectangle2D(head.tip().getX(), head.tip().getY(), 0, 0),
                        union(new Rectangle2D(head.left().getX(), head.left().getY(), 0, 0),
                                new Rectangle2D(head.right().getX(), head.right().getY(), 0, 0)));
            }
            case SQUARE, CIRCLE, DIAMOND -> radialEndingBounds(tip, strokeWidth);
            case BUTT -> {
                Point2D[] ends = buttEndpoints(from, tip, strokeWidth);
                yield union(
                        new Rectangle2D(ends[0].getX(), ends[0].getY(), 0, 0),
                        new Rectangle2D(ends[1].getX(), ends[1].getY(), 0, 0));
            }
        };
    }

    /**
     * 線分と両端のエンディングを含む外接矩形。
     * APのBBoxがエンディングを切り取らないよう、線幅分パディングする。
     */
    private static Rectangle2D boundsOf(Point2D start, Point2D end, float strokeWidth,
            LineEnding startEnding, LineEnding endEnding) {
        Rectangle2D bounds = new Rectangle2D(
                Math.min(start.getX(), end.getX()),
                Math.min(start.getY(), end.getY()), 0, 0);
        bounds = union(bounds, new Rectangle2D(start.getX(), start.getY(), 0, 0));
        bounds = union(bounds, new Rectangle2D(end.getX(), end.getY(), 0, 0));
        if (!startEnding.isNone()) {
            bounds = union(bounds, endingPathBounds(startEnding, end, start, strokeWidth));
        }
        if (!endEnding.isNone()) {
            bounds = union(bounds, endingPathBounds(endEnding, start, end, strokeWidth));
        }
        double pad = effectiveStrokeWidth(strokeWidth);
        return new Rectangle2D(bounds.getMinX() - pad, bounds.getMinY() - pad,
                bounds.getWidth() + pad * 2, bounds.getHeight() + pad * 2);
    }

    /** 旧バージョンの外接矩形（線分±線幅のみ）。 */
    private static Rectangle2D legacyBoundsOf(Point2D start, Point2D end, float strokeWidth) {
        double pad = Math.max(0.1, strokeWidth);
        double minX = Math.min(start.getX(), end.getX()) - pad;
        double minY = Math.min(start.getY(), end.getY()) - pad;
        double maxX = Math.max(start.getX(), end.getX()) + pad;
        double maxY = Math.max(start.getY(), end.getY()) + pad;
        return new Rectangle2D(minX, minY, maxX - minX, maxY - minY);
    }

    /** 前バージョン（旧形状の閉じた矢印）の外接矩形。 */
    private static Rectangle2D previousBoundsOf(Point2D start, Point2D end, float strokeWidth,
            LineEnding startEnding, LineEnding endEnding) {
        double minX = Math.min(start.getX(), end.getX());
        double minY = Math.min(start.getY(), end.getY());
        double maxX = Math.max(start.getX(), end.getX());
        double maxY = Math.max(start.getY(), end.getY());
        Rectangle2D bounds = new Rectangle2D(minX, minY, maxX - minX, maxY - minY);
        double size = Math.max(8, strokeWidth * 3);
        if (!startEnding.isNone()) {
            bounds = union(bounds, previousArrowHeadBounds(end, start, size));
        }
        if (!endEnding.isNone()) {
            bounds = union(bounds, previousArrowHeadBounds(start, end, size));
        }
        double pad = Math.max(0.1, strokeWidth);
        return new Rectangle2D(bounds.getMinX() - pad, bounds.getMinY() - pad,
                bounds.getWidth() + pad * 2, bounds.getHeight() + pad * 2);
    }

    /** 旧形状（半角28°・tipが線端）の矢じりの外接矩形。 */
    private static Rectangle2D previousArrowHeadBounds(Point2D from, Point2D tip, double size) {
        double minX = tip.getX();
        double minY = tip.getY();
        double maxX = tip.getX();
        double maxY = tip.getY();
        Point2D back = from.subtract(tip);
        double length = back.magnitude();
        if (length > 0) {
            Point2D dir = back.multiply(size / length);
            double angle = Math.toRadians(28);
            for (Point2D p : new Point2D[]{
                    tip.add(rotateVector(dir, angle)),
                    tip.add(rotateVector(dir, -angle))}) {
                minX = Math.min(minX, p.getX());
                minY = Math.min(minY, p.getY());
                maxX = Math.max(maxX, p.getX());
                maxY = Math.max(maxY, p.getY());
            }
        }
        return new Rectangle2D(minX, minY, maxX - minX, maxY - minY);
    }

    private static Rectangle2D union(Rectangle2D a, Rectangle2D b) {
        double minX = Math.min(a.getMinX(), b.getMinX());
        double minY = Math.min(a.getMinY(), b.getMinY());
        double maxX = Math.max(a.getMaxX(), b.getMaxX());
        double maxY = Math.max(a.getMaxY(), b.getMaxY());
        return new Rectangle2D(minX, minY, maxX - minX, maxY - minY);
    }

    private static Point2D rotateVector(Point2D v, double rad) {
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        return new Point2D(v.getX() * cos - v.getY() * sin,
                v.getX() * sin + v.getY() * cos);
    }
}
