package com.ppap2.service;

import java.util.ArrayList;
import java.util.List;

import com.ppap2.model.InkAnnotation;
import com.ppap2.model.InkPoint;
import com.ppap2.model.InkStroke;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfPage;
import com.ppap2.model.UnsupportedAnnotation;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;

/**
 * 表示座標での annotation ヒットテスト。
 * 未対応 annotation は選択不可（仕様9）のため対象外。
 *
 * <p>消しゴム用のストローク判定も行う。ユーザー空間と表示空間は回転・反転
 * （等長変換）で結ばれているため距離は等しく、どちらの空間で比較してもよい。</p>
 */
public final class AnnotationHitTestService {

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
     * 指定位置に触れる手書き annotation を全て返す（消しゴム、仕様11）。
     *
     * @param userPoint ユーザー空間での位置
     * @param radius    判定半径（pt）
     */
    public List<InkAnnotation> inkHits(PdfPage page, Point2D userPoint, double radius) {
        List<InkAnnotation> hits = new ArrayList<>();
        for (PdfAnnotationObject model : page.getAnnotations()) {
            if (model instanceof InkAnnotation ink && strokeHit(ink, userPoint, radius)) {
                hits.add(ink);
            }
        }
        return hits;
    }

    /**
     * 投げ縄選択: 閉多角形（表示空間）が annotation の表示矩形と交わるものを全て返す。
     * 多角形は最後の点と最初の点を結んで閉じた領域として扱う。未対応 annotation
     * （UnsupportedAnnotation）は選択不可（仕様9）のため対象外。
     */
    public List<PdfAnnotationObject> lassoHits(List<PdfAnnotationObject> annotations,
            PdfPage page, List<Point2D> polygon) {
        List<PdfAnnotationObject> hits = new ArrayList<>();
        if (polygon.size() < 2) {
            return hits;
        }
        for (PdfAnnotationObject a : annotations) {
            if (a instanceof UnsupportedAnnotation) {
                continue;
            }
            Rectangle2D displayBounds = PageCoordinateMapper.rectToDisplay(a.getBounds(), page);
            if (polygonIntersectsBounds(polygon, displayBounds)) {
                hits.add(a);
            }
        }
        return hits;
    }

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

    /** ストロークのどれかの線分・点が円内に入っていれば true。 */
    private static boolean strokeHit(InkAnnotation ink, Point2D p, double radius) {
        for (InkStroke stroke : ink.getStrokes()) {
            List<InkPoint> points = stroke.getPoints();
            if (points.isEmpty()) {
                continue;
            }
            if (points.size() == 1) {
                InkPoint only = points.get(0);
                if (p.distance(only.getX(), only.getY()) <= radius + ink.getStrokeWidth() / 2) {
                    return true;
                }
                continue;
            }
            for (int i = 0; i + 1 < points.size(); i++) {
                InkPoint a = points.get(i);
                InkPoint b = points.get(i + 1);
                if (distToSegment(p.getX(), p.getY(),
                        a.getX(), a.getY(), b.getX(), b.getY())
                        <= radius + ink.getStrokeWidth() / 2) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 点と線分の最短距離。 */
    public static double distToSegment(double px, double py,
            double ax, double ay, double bx, double by) {
        double dx = bx - ax;
        double dy = by - ay;
        double len2 = dx * dx + dy * dy;
        double t = len2 == 0 ? 0
                : ((px - ax) * dx + (py - ay) * dy) / len2;
        t = Math.max(0, Math.min(1, t));
        return Math.hypot(px - (ax + t * dx), py - (ay + t * dy));
    }
}
