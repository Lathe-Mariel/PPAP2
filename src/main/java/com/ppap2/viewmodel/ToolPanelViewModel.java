package com.ppap2.viewmodel;

import com.ppap2.adapter.AppPreferences;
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

import java.util.List;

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
    /** ペン1〜3の独自プロパティ（色と線幅）。前回終了時の設定を読み込む。 */
    private final List<PenSettings> pens;

    public ToolPanelViewModel() {
        pens = List.of(
                new PenSettings(
                        AppPreferences.loadPenColor(0, Color.rgb(220, 40, 40)),
                        AppPreferences.loadPenWidth(0, 1.0)),
                new PenSettings(
                        AppPreferences.loadPenColor(1, Color.rgb(40, 80, 220)),
                        AppPreferences.loadPenWidth(1, 2.0)),
                new PenSettings(
                        AppPreferences.loadPenColor(2, Color.rgb(40, 150, 40)),
                        AppPreferences.loadPenWidth(2, 3.0)));
    }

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

    /** ペン1〜3の独自プロパティ（index は 0 起動: ペン1=0, ペン2=1, ペン3=2）。 */
    public PenSettings getPen(int index) {
        return pens.get(index);
    }

    /** ペン設定を永続化する（index は 0 起動）。 */
    public void persistPen(int index) {
        PenSettings pen = pens.get(index);
        AppPreferences.savePenSettings(index, pen.getColor(), pen.getStrokeWidth());
    }
}
