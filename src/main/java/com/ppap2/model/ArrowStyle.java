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

    /** PDFのラインエンディング値（PDF 32000 LE）。 */
    public String[] toLineEndings() {
        return switch (this) {
            case NONE -> new String[]{"None", "None"};
            case END_ARROW -> new String[]{"None", "OpenArrow"};
            case START_ARROW -> new String[]{"OpenArrow", "None"};
            case BOTH_ARROW -> new String[]{"OpenArrow", "OpenArrow"};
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
