package com.ppap2.model;

import javafx.scene.paint.Color;

/** リンタ（表記統一）チェックワード。PDFには保存せずアプリ設定として管理する。 */
public final class LinterWord {

    private final String word;
    /** ワードごとのハイライト色（未指定時は既定色）。 */
    private final Color color;
    /** リンタ検索の対象にするか（ON/OFF・改修）。 */
    private boolean enabled;

    public LinterWord(String word, Color color) {
        this(word, color, true);
    }

    /** ON/OFF を指定して生成する（改修）。 */
    public LinterWord(String word, Color color, boolean enabled) {
        this.word = word == null ? "" : word;
        this.color = color == null ? Color.ORANGE : color;
        this.enabled = enabled;
    }

    public String getWord() {
        return word;
    }

    public Color getColor() {
        return color;
    }

    /** リンタ検索の対象か（改修）。 */
    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isValid() {
        return !word.isBlank();
    }
}
