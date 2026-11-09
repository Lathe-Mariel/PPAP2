package com.ppap2.model;

import javafx.scene.paint.Color;

/** リンタ（表記統一）チェックワード。PDFには保存せずアプリ設定として管理する。 */
public final class LinterWord {

    private final String word;
    /** ワードごとのハイライト色（未指定時は既定色）。 */
    private final Color color;

    public LinterWord(String word, Color color) {
        this.word = word == null ? "" : word;
        this.color = color == null ? Color.ORANGE : color;
    }

    public String getWord() {
        return word;
    }

    public Color getColor() {
        return color;
    }

    public boolean isValid() {
        return !word.isBlank();
    }
}
