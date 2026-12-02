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

package com.ppap2.service;

import java.util.ArrayList;
import java.util.List;

import com.ppap2.model.CircleAnnotation;
import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.InkAnnotation;
import com.ppap2.model.InkPoint;
import com.ppap2.model.InkStroke;
import com.ppap2.model.LineAnnotation;
import com.ppap2.model.LineEnding;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfPage;
import com.ppap2.model.SquareAnnotation;
import com.ppap2.model.StrikeoutAnnotation;
import com.ppap2.model.UnsupportedAnnotation;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;

/**
 * 表示座標での annotation ヒットテスト。
 * 未対応 annotation は選択不可（仕様9）のため対象外。
 */
public final class AnnotationHitTestService {

    /** 円弧の多角形近似に使う分割数（投げ縄の実形状判定用）。 */
    private static final int ELLIPSE_SEGMENTS = 48;
    /** 細い線・ストロークでも当たるよう最低限確保する表示空間の許容幅（pt）。 */
    private static final double MIN_HIT_TOLERANCE = 0.5;

    public AnnotationHitTestService() {
    }

    /** 表示空間の点を含む最前面の annotation を返す（無ければ null）。 */
    public PdfAnnotationObject hitTest(List<PdfAnnotationObject> annotations, PdfPage page,
            Point2D displayPoint) {
        for (int i = annotations.size() - 1; i >= 0; i--) {
            PdfAnnotationObject a = annotations.get(i);
            if (a instanceof UnsupportedAnnotation) {
                continue;
            }
            Rectangle2D displayBounds = PageCoordinateMapper.rectToDisplay(a.getBounds(), page);
            if (displayBounds.contains(displayPoint)) {
                return a;
            }
        }
        return null;
    }

    /**
     * 投げ縄選択: 閉多角形（表示空間）が annotation の表示矩形と交わるものを全て返す。
     * 多角形は最後の点と最初の点を結んで閉じた領域として扱う。未対応 annotation
     * （UnsupportedAnnotation）は選択不可（仕様9）のため対象外。
     */
    public List<PdfAnnotationObject> lassoHits(List<PdfAnnotationObject> annotations,
            PdfPage page, List<Point2D> polygon) {
        return lassoHits(annotations, page, polygon, false);
    }

    /**
     * 投げ縄選択（改修: 実形状判定）。
     *
     * @param objectGeometry true のとき、外接矩形ではなくオブジェクト自身の形状
     *        （手書きのストローク・直線・図形の輪郭・取消し線など）と投げ縄の
     *        交差で判定する。Ctrl 押下中の投げ縄選択で使う。
     */
    public List<PdfAnnotationObject> lassoHits(List<PdfAnnotationObject> annotations,
            PdfPage page, List<Point2D> polygon, boolean objectGeometry) {
        List<PdfAnnotationObject> hits = new ArrayList<>();
        if (polygon.size() < 2) {
            return hits;
        }
        for (PdfAnnotationObject a : annotations) {
            if (a instanceof UnsupportedAnnotation) {
                continue;
            }
            Rectangle2D displayBounds = PageCoordinateMapper.rectToDisplay(a.getBounds(), page);
            // 外接矩形と交わらない投げ縄は実形状とも交わらない（広域判定）
            if (!polygonIntersectsBounds(polygon, displayBounds)) {
                continue;
            }
            if (!objectGeometry || intersectsObjectGeometry(a, page, polygon)) {
                hits.add(a);
            }
        }
        return hits;
    }

    // ------------------------------------------------------------ 実形状判定

    /**
     * annotation の実際の形状と投げ縄多角形が交わるか。
     * 塗りつぶし領域（ハイライト等）は領域、線・ストロークは線幅を考慮した
     * 線分として判定する。
     */
    private static boolean intersectsObjectGeometry(PdfAnnotationObject a, PdfPage page,
            List<Point2D> polygon) {
        return switch (a) {
            case InkAnnotation ink -> inkIntersects(ink, page, polygon);
            case LineAnnotation line -> lineIntersects(line, page, polygon);
            case SquareAnnotation square -> rectOutlineIntersects(
                    PageCoordinateMapper.rectToDisplay(square.getBounds(), page), polygon,
                    halfStroke(square.getStrokeWidth()));
            case CircleAnnotation circle -> circleIntersects(circle, page, polygon);
            case HighlightAnnotation highlight -> quadsIntersect(highlight, page, polygon);
            case StrikeoutAnnotation strikeout -> strikeoutIntersects(strikeout, page, polygon);
            // テキストメモ・画像・コメントアイコンは外接矩形がオブジェクトの領域そのもの
            default -> true;
        };
    }

    /**
     * 円: 画面表示と同じ /Rect から 1pt 内側の楕円で判定する（改修）。
     *
     * <p>塗りつぶし色がある円は楕円の内側もオブジェクトの領域として扱い、
     * 投げ縄が内部だけを囲んだ場合も選択できるようにする。</p>
     */
    private static boolean circleIntersects(CircleAnnotation circle, PdfPage page,
            List<Point2D> polygon) {
        Rectangle2D area = PageCoordinateMapper.rectToDisplay(circle.getBounds(), page);
        double inset = CircleAnnotation.appearanceInset(area.getWidth(), area.getHeight());
        Rectangle2D ellipse = new Rectangle2D(
                area.getMinX() + inset, area.getMinY() + inset,
                Math.max(0.01, area.getWidth() - 2 * inset),
                Math.max(0.01, area.getHeight() - 2 * inset));
        if (circle.getFillColor() != null) {
            return polygonsIntersect(polygon, ellipsePolygon(ellipse));
        }
        return ellipseOutlineIntersects(ellipse, polygon,
                halfStroke(circle.getStrokeWidth()));
    }

    /** 手書き: 各ストロークの線分（線幅を考慮）と投げ縄の交差。 */
    private static boolean inkIntersects(InkAnnotation ink, PdfPage page,
            List<Point2D> polygon) {
        double tolerance = halfStroke(ink.getStrokeWidth());
        for (InkStroke stroke : ink.getStrokes()) {
            List<Point2D> points = new ArrayList<>(stroke.getPoints().size());
            for (InkPoint p : stroke.getPoints()) {
                points.add(PageCoordinateMapper.toDisplay(p.getX(), p.getY(), page));
            }
            if (points.size() == 1) {
                if (pointIntersectsPolygon(points.get(0), polygon, tolerance)) {
                    return true;
                }
                continue;
            }
            for (int i = 1; i < points.size(); i++) {
                if (polygonIntersectsSegment(polygon, points.get(i - 1), points.get(i),
                        tolerance)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 直線・矢印: 本体線分と両端のエンディング形状と投げ縄の交差。 */
    private static boolean lineIntersects(LineAnnotation line, PdfPage page,
            List<Point2D> polygon) {
        Point2D start = PageCoordinateMapper.toDisplay(
                line.getStart().getX(), line.getStart().getY(), page);
        Point2D end = PageCoordinateMapper.toDisplay(
                line.getEnd().getX(), line.getEnd().getY(), page);
        float width = line.getStrokeWidth();
        if (polygonIntersectsSegment(polygon, start, end, halfStroke(width))) {
            return true;
        }
        return endingIntersects(line.getStartEnding(), end, start, width, polygon)
                || endingIntersects(line.getEndEnding(), start, end, width, polygon);
    }

    /** 直線のエンディング形状と投げ縄の交差（from は線のもう一方の端）。 */
    private static boolean endingIntersects(LineEnding ending, Point2D from, Point2D tip,
            float width, List<Point2D> polygon) {
        if (ending.isNone()) {
            return false;
        }
        double tolerance = halfStroke(width);
        switch (ending) {
            case CLOSED_ARROW -> {
                LineAnnotation.ArrowHead head = LineAnnotation.arrowHead(from, tip, width);
                return polygonsIntersect(polygon,
                        List.of(head.tip(), head.left(), head.right()));
            }
            case OPEN_ARROW -> {
                LineAnnotation.ArrowHead head = LineAnnotation.arrowHead(from, tip, width);
                return polygonIntersectsSegment(polygon, head.tip(), head.left(), tolerance)
                        || polygonIntersectsSegment(polygon, head.tip(), head.right(),
                                tolerance);
            }
            case BUTT -> {
                Point2D[] ends = LineAnnotation.buttEndpoints(from, tip, width);
                return polygonIntersectsSegment(polygon, ends[0], ends[1], tolerance);
            }
            case SQUARE -> {
                Rectangle2D area = LineAnnotation.radialEndingBounds(tip, width);
                return polygonsIntersect(polygon, rectangleCorners(area));
            }
            case CIRCLE -> {
                Rectangle2D area = LineAnnotation.radialEndingBounds(tip, width);
                return polygonsIntersect(polygon, ellipsePolygon(area));
            }
            case DIAMOND -> {
                double radius = LineAnnotation.endingRadius(width);
                return polygonsIntersect(polygon, List.of(
                        new Point2D(tip.getX(), tip.getY() - radius),
                        new Point2D(tip.getX() + radius, tip.getY()),
                        new Point2D(tip.getX(), tip.getY() + radius),
                        new Point2D(tip.getX() - radius, tip.getY())));
            }
            default -> {
                return false;
            }
        }
    }

    /** ハイライト: 行矩形群（塗りつぶし領域）と投げ縄の交差。 */
    private static boolean quadsIntersect(HighlightAnnotation highlight, PdfPage page,
            List<Point2D> polygon) {
        for (Rectangle2D q : highlight.getQuads()) {
            if (polygonIntersectsBounds(polygon,
                    PageCoordinateMapper.rectToDisplay(q, page))) {
                return true;
            }
        }
        return false;
    }

    /** 取消し線: 各行矩形の中央高さの線分（線幅を考慮）と投げ縄の交差。 */
    private static boolean strikeoutIntersects(StrikeoutAnnotation strikeout, PdfPage page,
            List<Point2D> polygon) {
        double tolerance = halfStroke(strikeout.getStrokeWidth());
        for (Rectangle2D q : strikeout.getQuads()) {
            Rectangle2D d = PageCoordinateMapper.rectToDisplay(q, page);
            double midY = d.getMinY() + d.getHeight() / 2;
            if (polygonIntersectsSegment(polygon,
                    new Point2D(d.getMinX(), midY),
                    new Point2D(d.getMaxX(), midY), tolerance)) {
                return true;
            }
        }
        return false;
    }

    /** 矩形の輪郭（4辺）と投げ縄の交差。 */
    private static boolean rectOutlineIntersects(Rectangle2D rect, List<Point2D> polygon,
            double tolerance) {
        List<Point2D> corners = rectangleCorners(rect);
        for (int i = 0; i < corners.size(); i++) {
            if (polygonIntersectsSegment(polygon, corners.get(i),
                    corners.get((i + 1) % corners.size()), tolerance)) {
                return true;
            }
        }
        return false;
    }

    /** 楕円の輪郭と投げ縄の交差（多角形近似）。 */
    private static boolean ellipseOutlineIntersects(Rectangle2D rect, List<Point2D> polygon,
            double tolerance) {
        List<Point2D> ellipse = ellipsePolygon(rect);
        for (int i = 0; i < ellipse.size(); i++) {
            if (polygonIntersectsSegment(polygon, ellipse.get(i),
                    ellipse.get((i + 1) % ellipse.size()), tolerance)) {
                return true;
            }
        }
        return false;
    }

    private static List<Point2D> rectangleCorners(Rectangle2D rect) {
        return List.of(
                new Point2D(rect.getMinX(), rect.getMinY()),
                new Point2D(rect.getMaxX(), rect.getMinY()),
                new Point2D(rect.getMaxX(), rect.getMaxY()),
                new Point2D(rect.getMinX(), rect.getMaxY()));
    }

    /** 楕円（外接矩形）を多角形として近似する。 */
    private static List<Point2D> ellipsePolygon(Rectangle2D rect) {
        double cx = rect.getMinX() + rect.getWidth() / 2;
        double cy = rect.getMinY() + rect.getHeight() / 2;
        double rx = rect.getWidth() / 2;
        double ry = rect.getHeight() / 2;
        List<Point2D> points = new ArrayList<>(ELLIPSE_SEGMENTS);
        for (int i = 0; i < ELLIPSE_SEGMENTS; i++) {
            double angle = 2 * Math.PI * i / ELLIPSE_SEGMENTS;
            points.add(new Point2D(cx + rx * Math.cos(angle), cy + ry * Math.sin(angle)));
        }
        return points;
    }

    private static double halfStroke(float strokeWidth) {
        return Math.max(MIN_HIT_TOLERANCE, strokeWidth / 2.0);
    }

    // ------------------------------------------------------- 線分と多角形

    /**
     * 線分が投げ縄多角形と交わるか（線分の端点が内側、多角形の辺と交差、
     * または線幅の許容範囲で近接する場合を含む）。
     */
    private static boolean polygonIntersectsSegment(List<Point2D> polygon, Point2D s1,
            Point2D s2, double tolerance) {
        if (pointInPolygon(s1, polygon) || pointInPolygon(s2, polygon)) {
            return true;
        }
        int n = polygon.size();
        for (int i = 0; i < n; i++) {
            Point2D p1 = polygon.get(i);
            Point2D p2 = polygon.get((i + 1) % n);
            if (segmentsWithinDistance(s1, s2, p1, p2, tolerance)) {
                return true;
            }
        }
        return false;
    }

    /** 点が投げ縄多角形の内側、または多角形の境界から tolerance 以内か。 */
    private static boolean pointIntersectsPolygon(Point2D point, List<Point2D> polygon,
            double tolerance) {
        if (pointInPolygon(point, polygon)) {
            return true;
        }
        int n = polygon.size();
        for (int i = 0; i < n; i++) {
            if (distancePointToSegment(point, polygon.get(i), polygon.get((i + 1) % n))
                    <= tolerance) {
                return true;
            }
        }
        return false;
    }

    /** 2線分の距離が tolerance 以下か。 */
    private static boolean segmentsWithinDistance(Point2D a1, Point2D a2, Point2D b1,
            Point2D b2, double tolerance) {
        if (segmentsIntersect(a1, a2, b1, b2)) {
            return true;
        }
        return distancePointToSegment(b1, a1, a2) <= tolerance
                || distancePointToSegment(b2, a1, a2) <= tolerance
                || distancePointToSegment(a1, b1, b2) <= tolerance
                || distancePointToSegment(a2, b1, b2) <= tolerance;
    }

    /** 点と線分の距離。 */
    private static double distancePointToSegment(Point2D p, Point2D a, Point2D b) {
        double dx = b.getX() - a.getX();
        double dy = b.getY() - a.getY();
        double lengthSquared = dx * dx + dy * dy;
        if (lengthSquared <= 0) {
            return p.distance(a);
        }
        double t = ((p.getX() - a.getX()) * dx + (p.getY() - a.getY()) * dy)
                / lengthSquared;
        t = Math.max(0, Math.min(1, t));
        return p.distance(a.getX() + t * dx, a.getY() + t * dy);
    }

    /** 2つの閉多角形が交わるか（頂点の内包と辺の交差）。 */
    private static boolean polygonsIntersect(List<Point2D> a, List<Point2D> b) {
        for (Point2D p : b) {
            if (pointInPolygon(p, a)) {
                return true;
            }
        }
        for (Point2D p : a) {
            if (pointInPolygon(p, b)) {
                return true;
            }
        }
        int an = a.size();
        int bn = b.size();
        for (int i = 0; i < an; i++) {
            Point2D a1 = a.get(i);
            Point2D a2 = a.get((i + 1) % an);
            for (int j = 0; j < bn; j++) {
                if (segmentsIntersect(a1, a2, b.get(j), b.get((j + 1) % bn))) {
                    return true;
                }
            }
        }
        return false;
    }

    // -------------------------------------------------------- 既存の判定

    /** 閉多角形が矩形と交わるか（矩形の隅が多角形内、多角形の頂点が矩形内、辺同士の交差）。 */
    static boolean polygonIntersectsBounds(List<Point2D> polygon, Rectangle2D bounds) {
        // 1) 矩形の4隅のいずれかが多角形の内側（= 矩形が多角形に囲まれている側）
        Point2D[] corners = {
            new Point2D(bounds.getMinX(), bounds.getMinY()),
            new Point2D(bounds.getMaxX(), bounds.getMinY()),
            new Point2D(bounds.getMaxX(), bounds.getMaxY()),
            new Point2D(bounds.getMinX(), bounds.getMaxY()),
        };
        for (Point2D corner : corners) {
            if (pointInPolygon(corner, polygon)) {
                return true;
            }
        }
        // 2) 多角形の頂点のいずれかが矩形の内側（= 矩形が多角形を囲んでいる側）
        for (Point2D p : polygon) {
            if (bounds.contains(p)) {
                return true;
            }
        }
        // 3) 多角形の辺と矩形の辺が交差する（部分的に重なる場合）
        int n = polygon.size();
        for (int i = 0; i < n; i++) {
            if (segmentIntersectsRect(polygon.get(i), polygon.get((i + 1) % n), bounds)) {
                return true;
            }
        }
        return false;
    }

    /** 点が閉多角形の内側にあるか（レイキャスティング法。境界上の結果は保証しない）。 */
    static boolean pointInPolygon(Point2D p, List<Point2D> polygon) {
        boolean inside = false;
        int n = polygon.size();
        for (int i = 0, j = n - 1; i < n; j = i++) {
            Point2D a = polygon.get(i);
            Point2D b = polygon.get(j);
            if ((a.getY() > p.getY()) != (b.getY() > p.getY())
                    && p.getX() < (b.getX() - a.getX()) * (p.getY() - a.getY())
                            / (b.getY() - a.getY()) + a.getX()) {
                inside = !inside;
            }
        }
        return inside;
    }

    /** 線分が矩形の4辺のいずれかと交差するか。 */
    private static boolean segmentIntersectsRect(Point2D s1, Point2D s2, Rectangle2D r) {
        Point2D tl = new Point2D(r.getMinX(), r.getMinY());
        Point2D tr = new Point2D(r.getMaxX(), r.getMinY());
        Point2D br = new Point2D(r.getMaxX(), r.getMaxY());
        Point2D bl = new Point2D(r.getMinX(), r.getMaxY());
        return segmentsIntersect(s1, s2, tl, tr)
                || segmentsIntersect(s1, s2, tr, br)
                || segmentsIntersect(s1, s2, br, bl)
                || segmentsIntersect(s1, s2, bl, tl);
    }

    /** 2つの線分が交差するか（端点が他方の線分上にある場合も交差とみなす）。 */
    private static boolean segmentsIntersect(Point2D p1, Point2D p2,
            Point2D p3, Point2D p4) {
        double d1 = cross(p3, p4, p1);
        double d2 = cross(p3, p4, p2);
        double d3 = cross(p1, p2, p3);
        double d4 = cross(p1, p2, p4);
        if (((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0))
                && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0))) {
            return true;
        }
        // 端点が他方の線分上にある（外積0 + 範囲内）場合も交差
        return (d1 == 0 && onSegment(p3, p4, p1))
                || (d2 == 0 && onSegment(p3, p4, p2))
                || (d3 == 0 && onSegment(p1, p2, p3))
                || (d4 == 0 && onSegment(p1, p2, p4));
    }

    /** 外積 (b-a) × (c-a) の z 成分。 */
    private static double cross(Point2D a, Point2D b, Point2D c) {
        return (b.getX() - a.getX()) * (c.getY() - a.getY())
                - (b.getY() - a.getY()) * (c.getX() - a.getX());
    }

    /** 点 c が線分 ab 上にあるか（外積0の前提で範囲のみ判定）。 */
    private static boolean onSegment(Point2D a, Point2D b, Point2D c) {
        return c.getX() >= Math.min(a.getX(), b.getX()) && c.getX() <= Math.max(a.getX(), b.getX())
                && c.getY() >= Math.min(a.getY(), b.getY()) && c.getY() <= Math.max(a.getY(), b.getY());
    }
}
