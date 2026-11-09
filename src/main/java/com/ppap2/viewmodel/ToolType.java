package com.ppap2.viewmodel;

/**
 * ツールパネルで選択できるツール。
 */
public enum ToolType {

    /** annotation の選択・編集ツール */
    SELECT("選択"),
    /** 元PDFテキストの選択（仕様10） */
    TEXT_SELECT("テキスト選択"),
    /** コメント追加（Subtype=Text） */
    COMMENT("コメント"),
    /** テキストメモ追加（Subtype=FreeText） */
    TEXT_MEMO("テキストメモ"),
    /** 矩形ハイライト追加（Subtype=Highlight） */
    HIGHLIGHT("ハイライト"),
    /** 手書きメモ（Subtype=Ink、仕様11） */
    PEN("ペン"),
    /** 直線（Subtype=Line） */
    LINE("直線"),
    /** 四角形（Subtype=Square） */
    SQUARE("四角"),
    /** 円（Subtype=Circle） */
    CIRCLE("円"),
    /** 矢印（Subtype=Line + 終点矢印） */
    ARROW("矢印"),
    /** 消しゴム（Ink注釈の削除） */
    ERASER("消しゴム"),
    /** 画像注釈の追加（Subtype=Stamp、仕様22） */
    IMAGE("画像");

    private final String label;

    ToolType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /** 図形作成ツール（直線・四角・円・矢印）か。 */
    public boolean isShapeTool() {
        return this == LINE || this == SQUARE || this == CIRCLE || this == ARROW;
    }

    /** ドラッグで領域/端点を作成するツールか。 */
    public boolean isDragCreateTool() {
        return this == TEXT_MEMO || this == HIGHLIGHT || isShapeTool();
    }
}
