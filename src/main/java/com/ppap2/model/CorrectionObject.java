package com.ppap2.model;

import java.util.ArrayList;
import java.util.List;

import javafx.geometry.Rectangle2D;

/**
 * 編集中の校正指示（1指示 = 1オブジェクト）。
 *
 * <p>CorrectionObject 自体はPDFに保存されない。保存時は
 * {@link com.ppap2.service.CorrectionRenderer} が FreeText + Shape群へ
 * 分解する。再読込時は復元されず、分解後の annotation として表示・編集される。</p>
 */
public final class CorrectionObject {

    private final CorrectionType type;
    /** 対象文字列の行矩形群（表示空間・ページ左上原点・Y下向き）。 */
    private final List<Rectangle2D> targetLines;
    /** 指示ラベル（「トルツメ」等の表示文字）。 */
    private final String label;
    /** 補足テキスト（修正後文字列・挿入文字列等）。null可。 */
    private final String note;
    private final AnnotationGroup group;

    public CorrectionObject(CorrectionType type, List<Rectangle2D> targetLines,
            String label, String note) {
        this.type = type;
        this.targetLines = new ArrayList<>(targetLines);
        this.label = label;
        this.note = note;
        this.group = new AnnotationGroup();
    }

    public CorrectionType getType() {
        return type;
    }

    /** 対象文字列の行矩形群（表示空間）。 */
    public List<Rectangle2D> getTargetLines() {
        return targetLines;
    }

    /** 対象全体の外接矩形（表示空間）。 */
    public Rectangle2D getTargetBounds() {
        double minX = Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        for (Rectangle2D r : targetLines) {
            minX = Math.min(minX, r.getMinX());
            minY = Math.min(minY, r.getMinY());
            maxX = Math.max(maxX, r.getMaxX());
            maxY = Math.max(maxY, r.getMaxY());
        }
        return new Rectangle2D(minX, minY, maxX - minX, maxY - minY);
    }

    public String getLabel() {
        return label;
    }

    public String getNote() {
        return note;
    }

    public AnnotationGroup getGroup() {
        return group;
    }
}
