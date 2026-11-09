package com.ppap2.viewmodel;

import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.TextMemoAnnotation;

import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.scene.paint.Color;

/**
 * ツールパネルの状態（選択ツール・作成時の色・作成者等）。
 */
public final class ToolPanelViewModel {

    private final ObjectProperty<ToolType> selectedTool =
            new SimpleObjectProperty<>(ToolType.SELECT);
    /** コメント・テキストメモの色。 */
    private final ObjectProperty<Color> color =
            new SimpleObjectProperty<>(CommentAnnotation.DEFAULT_COLOR);
    /** ハイライトの色（4色プリセット）。 */
    private final ObjectProperty<Color> highlightColor =
            new SimpleObjectProperty<>(HighlightAnnotation.YELLOW);
    /** コメント作成者。 */
    private final StringProperty author = new SimpleStringProperty("編集者");
    /** テキストメモのフォント。 */
    private final ObjectProperty<String> memoFontFamily =
            new SimpleObjectProperty<>(TextMemoAnnotation.FONT_GOTHIC);
    /** ペン・図形の線幅（pt、仕様11: 線幅変更）。 */
    private final DoubleProperty strokeWidth = new SimpleDoubleProperty(2.0);

    public ObjectProperty<ToolType> selectedToolProperty() {
        return selectedTool;
    }

    public ToolType getSelectedTool() {
        return selectedTool.get();
    }

    public void setSelectedTool(ToolType tool) {
        selectedTool.set(tool);
    }

    public ObjectProperty<Color> colorProperty() {
        return color;
    }

    public Color getColor() {
        return color.get();
    }

    public ObjectProperty<Color> highlightColorProperty() {
        return highlightColor;
    }

    public Color getHighlightColor() {
        return highlightColor.get();
    }

    public StringProperty authorProperty() {
        return author;
    }

    public String getAuthor() {
        return author.get();
    }

    public ObjectProperty<String> memoFontFamilyProperty() {
        return memoFontFamily;
    }

    public String getMemoFontFamily() {
        return memoFontFamily.get();
    }

    public DoubleProperty strokeWidthProperty() {
        return strokeWidth;
    }

    public double getStrokeWidth() {
        return strokeWidth.get();
    }

    public void setStrokeWidth(double width) {
        strokeWidth.set(width);
    }
}
