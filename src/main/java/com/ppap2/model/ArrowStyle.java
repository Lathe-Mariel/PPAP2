package com.ppap2.model;

/** 線注釈の矢印（ラインエンディング）スタイル。 */
public enum ArrowStyle {

    /** 矢印なし */
    NONE,
    /** 終点に矢印 */
    END_ARROW,
    /** 始点に矢印 */
    START_ARROW,
    /** 両端矢印 */
    BOTH_ARROW;

    /** PDFのラインエンディング値（PDF 32000 LE）。ClosedArrow = 塗り潰し三角形（▲）。 */
    public String[] toLineEndings() {
        return switch (this) {
            case NONE -> new String[]{"None", "None"};
            case END_ARROW -> new String[]{"None", "ClosedArrow"};
            case START_ARROW -> new String[]{"ClosedArrow", "None"};
            case BOTH_ARROW -> new String[]{"ClosedArrow", "ClosedArrow"};
        };
    }

    public static ArrowStyle fromLineEndings(String start, String end) {
        boolean startArrow = start != null && start.contains("Arrow");
        boolean endArrow = end != null && end.contains("Arrow");
        if (startArrow && endArrow) {
            return BOTH_ARROW;
        }
        if (endArrow) {
            return END_ARROW;
        }
        if (startArrow) {
            return START_ARROW;
        }
        return NONE;
    }
}
