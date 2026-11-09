package com.ppap2.service;

import java.util.ArrayList;
import java.util.List;

import com.ppap2.model.AnnotationGroup;
import com.ppap2.model.ArrowStyle;
import com.ppap2.model.CircleAnnotation;
import com.ppap2.model.CorrectionObject;
import com.ppap2.model.CorrectionType;
import com.ppap2.model.LineAnnotation;
import com.ppap2.model.PdfAnnotationObject;
import com.ppap2.model.PdfPage;
import com.ppap2.model.SquareAnnotation;
import com.ppap2.model.TextMemoAnnotation;

import javafx.geometry.Point2D;
import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * 校正指示（仕様17・18）を annotation 群（FreeText + Line/Square/Circle）へ分解する。
 *
 * <p>位置計算は表示空間（左上原点・Y下向き）で行い、生成時にユーザー空間へ変換する。
 * 校正赤字を想定し、色は全て赤。生成した annotation は {@link AnnotationGroup} で
 * 束ねられ、セッション中はグループ単位で選択・移動・Undoされる。</p>
 */
public final class CorrectionRenderer {

    /** 校正指示の色（赤字）。 */
    public static final Color CORRECTION_COLOR = Color.rgb(220, 40, 40);
    private static final float STROKE_WIDTH = 1.5f;
    private static final float LABEL_FONT_SIZE = 10f;

    private CorrectionRenderer() {
    }

    /** 校正指示を構成する annotation 群を生成する（ユーザー空間）。 */
    public static List<PdfAnnotationObject> render(CorrectionObject correction, PdfPage page) {
        List<Rectangle2D> lines = correction.getTargetLines();
        if (lines.isEmpty()) {
            return List.of();
        }
        Rectangle2D bounds = correction.getTargetBounds();
        String note = correction.getNote() == null ? "" : correction.getNote();
        List<PdfAnnotationObject> members = new ArrayList<>();

        switch (correction.getType()) {
            case DELETE -> strikeAll(members, lines, page);
            case INSERT -> {
                // 挿入位置に ^= 記号、上に挿入文字列
                Rectangle2D first = lines.get(0);
                double x = first.getMinX();
                double y = first.getMaxY();
                addLine(members, page, new Point2D(x - 3, y + 4), new Point2D(x, y));
                addLine(members, page, new Point2D(x, y), new Point2D(x + 3, y + 4));
                if (!note.isEmpty()) {
                    addLabel(members, page, note, x, first.getMinY() - 16, false);
                }
            }
            case REPLACE -> {
                // 取消線 + 上に修正後文字列（行末に寄せる）
                strikeAll(members, lines, page);
                Rectangle2D first = lines.get(0);
                if (!note.isEmpty()) {
                    double w = note.length() * LABEL_FONT_SIZE + 4;
                    addLabel(members, page, note,
                            first.getMaxX() - w / 2, first.getMinY() - 16, false);
                }
            }
            case LINE_BREAK -> {
                // 改行位置に ↵ と縦線
                Rectangle2D first = lines.get(0);
                double x = first.getMinX();
                addLabel(members, page, "↵", x + 6, first.getMinY() - 10, false);
                addLine(members, page,
                        new Point2D(x, first.getMinY() + 2),
                        new Point2D(x, first.getMaxY() + 8));
            }
            case TORITSUME -> {
                // 仕様19: FreeText「トルツメ」+ 縦リーダー線 + 横取消線
                Rectangle2D first = lines.get(0);
                double strikeY = (first.getMinY() + first.getMaxY()) / 2;
                strikeAll(members, lines, page);
                double labelY = first.getMinY() - 30;
                double labelX = bounds.getMinX() + bounds.getWidth() / 2;
                addLabel(members, page, correction.getLabel(), labelX, labelY, true);
                addLine(members, page,
                        new Point2D(labelX, labelY + 6),
                        new Point2D(labelX, strikeY));
            }
            case TSUME, AKI -> {
                // 対象左上に指示語 + 矢印リーダー
                Rectangle2D first = lines.get(0);
                double labelX = first.getMinX() - 8;
                double labelY = first.getMinY() - 26;
                addLabel(members, page, correction.getLabel(), labelX, labelY, true);
                addLine(members, page,
                        new Point2D(labelX, labelY + 6),
                        new Point2D(first.getMinX(), (first.getMinY() + first.getMaxY()) / 2),
                        ArrowStyle.END_ARROW);
            }
            case MOVE -> {
                // 囲み + 移動方向の矢印 + 指示語
                addSquare(members, page, bounds);
                double tipX = bounds.getMaxX();
                double tipY = bounds.getMinY() - 24;
                addLine(members, page,
                        new Point2D(tipX, bounds.getMinY()),
                        new Point2D(tipX, tipY),
                        ArrowStyle.END_ARROW);
                addLabel(members, page, correction.getLabel(), tipX + 4, tipY - 8, false);
            }
            case CONFIRM -> {
                // 円囲み + 上に「要確認」
                addCircle(members, page, bounds);
                double labelX = bounds.getMinX() + bounds.getWidth() / 2;
                double labelY = bounds.getMinY() - 26;
                addLabel(members, page, correction.getLabel(), labelX, labelY, true);
                addLine(members, page,
                        new Point2D(labelX, labelY + 6),
                        new Point2D(labelX, bounds.getMinY()));
            }
            default -> {
            }
        }

        AnnotationGroup group = correction.getGroup();
        for (PdfAnnotationObject member : members) {
            group.add(member);
        }
        return members;
    }

    // ---------------------------------------------------------------- parts

    /** 対象の各行に横取消線を引く。 */
    private static void strikeAll(List<PdfAnnotationObject> members,
            List<Rectangle2D> lines, PdfPage page) {
        for (Rectangle2D line : lines) {
            double y = (line.getMinY() + line.getMaxY()) / 2;
            addLine(members, page, new Point2D(line.getMinX(), y),
                    new Point2D(line.getMaxX(), y));
        }
    }

    private static void addLine(List<PdfAnnotationObject> members, PdfPage page,
            Point2D start, Point2D end) {
        addLine(members, page, start, end, ArrowStyle.NONE);
    }

    private static void addLine(List<PdfAnnotationObject> members, PdfPage page,
            Point2D start, Point2D end, ArrowStyle arrow) {
        members.add(new LineAnnotation(
                PageCoordinateMapper.toUser(start.getX(), start.getY(), page),
                PageCoordinateMapper.toUser(end.getX(), end.getY(), page),
                CORRECTION_COLOR, STROKE_WIDTH, arrow));
    }

    /** 表示空間の矩形を囲む Square。 */
    private static void addSquare(List<PdfAnnotationObject> members, PdfPage page,
            Rectangle2D rect) {
        members.add(new SquareAnnotation(
                PageCoordinateMapper.rectToUser(rect, page), CORRECTION_COLOR, STROKE_WIDTH));
    }

    /** 表示空間の矩形を囲む Circle。 */
    private static void addCircle(List<PdfAnnotationObject> members, PdfPage page,
            Rectangle2D rect) {
        members.add(new CircleAnnotation(
                PageCoordinateMapper.rectToUser(rect, page), CORRECTION_COLOR, STROKE_WIDTH));
    }

    /** 指示語 FreeText。(x, y) はラベル中心（表示空間）。 */
    private static void addLabel(List<PdfAnnotationObject> members, PdfPage page,
            String text, double x, double y, boolean centered) {
        double w = text.length() * LABEL_FONT_SIZE + 4;
        double left = centered ? x - w / 2 : x;
        Rectangle2D display = new Rectangle2D(left, y, w, LABEL_FONT_SIZE + 4);
        members.add(new TextMemoAnnotation(
                PageCoordinateMapper.rectToUser(display, page), text, CORRECTION_COLOR,
                TextMemoAnnotation.FONT_GOTHIC, LABEL_FONT_SIZE));
    }
}
