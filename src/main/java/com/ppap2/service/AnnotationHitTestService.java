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
