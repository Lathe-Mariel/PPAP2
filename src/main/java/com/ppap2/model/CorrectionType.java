package com.ppap2.model;

/** 校正指示の種別（9種）。 */
public enum CorrectionType {

    /** 削除（取消線） */
    DELETE("削除"),
    /** 挿入（挿入記号 + 文字） */
    INSERT("挿入"),
    /** 修正（取消線 + 修正後文字） */
    REPLACE("修正"),
    /** 改行 */
    LINE_BREAK("改行"),
    /** トルツメ */
    TORITSUME("トルツメ"),
    /** ツメ */
    TSUME("ツメ"),
    /** アキ */
    AKI("アキ"),
    /** 移動 */
    MOVE("移動"),
    /** 要確認 */
    CONFIRM("要確認");

    private final String label;

    CorrectionType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
