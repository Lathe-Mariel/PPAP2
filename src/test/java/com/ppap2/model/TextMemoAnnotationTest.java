package com.ppap2.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/** テキストメモの行間（改修）のテスト。 */
class TextMemoAnnotationTest {

    private static final Rectangle2D RECT = new Rectangle2D(10, 10, 100, 30);
    private static final Color COLOR = Color.rgb(220, 40, 40);

    @Test
    void defaultLineSpacingIsApplied() {
        TextMemoAnnotation memo = new TextMemoAnnotation(RECT, "本文", COLOR,
                TextMemoAnnotation.FONT_GOTHIC, 12);
        assertEquals(TextMemoAnnotation.DEFAULT_LINE_SPACING, memo.getLineSpacing(), 0.001);
    }

    @Test
    void lineSpacingConstructorIsUsed() {
        TextMemoAnnotation memo = new TextMemoAnnotation(RECT, "本文", COLOR,
                TextMemoAnnotation.FONT_GOTHIC, 12, 1.6);
        assertEquals(1.6, memo.getLineSpacing(), 0.001);
    }

    @Test
    void lineSpacingIsClamped() {
        TextMemoAnnotation memo = new TextMemoAnnotation(RECT, "本文", COLOR,
                TextMemoAnnotation.FONT_GOTHIC, 12);
        memo.setLineSpacing(0.01);
        assertEquals(TextMemoAnnotation.MIN_LINE_SPACING, memo.getLineSpacing(), 0.001);
        memo.setLineSpacing(100);
        assertEquals(TextMemoAnnotation.MAX_LINE_SPACING, memo.getLineSpacing(), 0.001);
        memo.setLineSpacing(Double.NaN);
        assertEquals(TextMemoAnnotation.DEFAULT_LINE_SPACING, memo.getLineSpacing(), 0.001);
    }

    @Test
    void copyPreservesLineSpacing() {
        TextMemoAnnotation memo = new TextMemoAnnotation(RECT, "本文", COLOR,
                TextMemoAnnotation.FONT_GOTHIC, 12, 1.6);
        TextMemoAnnotation copy = (TextMemoAnnotation) memo.copy();
        assertEquals(1.6, copy.getLineSpacing(), 0.001);
    }
}
