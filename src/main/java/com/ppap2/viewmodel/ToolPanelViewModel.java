package com.ppap2.viewmodel;

import com.ppap2.adapter.AppPreferences;
import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.TextMemoAnnotation;

import javafx.beans.property.ObjectProperty;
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
    /** コメント作成者。 */
    private final StringProperty author = new SimpleStringProperty("編集者");
    /** テキストメモのフォント。 */
    private final ObjectProperty<String> memoFontFamily =
            new SimpleObjectProperty<>(TextMemoAnnotation.FONT_GOTHIC);
    /** ペン1〜3の独自プロパティ（色と線幅）。前回終了時の設定を読み込む。 */
    private final List<PenSettings> pens;
    /** ハイライト1〜3の独自プロパティ（色と透明度）。前回終了時の設定を読み込む。 */
    private final List<HighlightSettings> highlights;
    /** 図形（直線・四角・円・矢印）の独自プロパティ（色と線幅）。前回終了時の設定を読み込む。 */
    private final List<PenSettings> shapes;

    public ToolPanelViewModel() {
        pens = List.of(
                new PenSettings(
                        AppPreferences.loadPenColor(0, Color.rgb(220, 40, 40)),
                        AppPreferences.loadPenWidth(0, 1.0),
                        AppPreferences.loadPenOpacity(0, 1.0)),
                new PenSettings(
                        AppPreferences.loadPenColor(1, Color.rgb(40, 80, 220)),
                        AppPreferences.loadPenWidth(1, 2.0),
                        AppPreferences.loadPenOpacity(1, 1.0)),
                new PenSettings(
                        AppPreferences.loadPenColor(2, Color.rgb(40, 150, 40)),
                        AppPreferences.loadPenWidth(2, 3.0),
                        AppPreferences.loadPenOpacity(2, 1.0)));
        highlights = List.of(
                new HighlightSettings(
                        AppPreferences.loadHighlightColor(0, opaque(HighlightAnnotation.YELLOW)),
                        AppPreferences.loadHighlightOpacity(0, HighlightAnnotation.YELLOW.getOpacity())),
                new HighlightSettings(
                        AppPreferences.loadHighlightColor(1, opaque(HighlightAnnotation.GREEN)),
                        AppPreferences.loadHighlightOpacity(1, HighlightAnnotation.GREEN.getOpacity())),
                new HighlightSettings(
                        AppPreferences.loadHighlightColor(2, opaque(HighlightAnnotation.BLUE)),
                        AppPreferences.loadHighlightOpacity(2, HighlightAnnotation.BLUE.getOpacity())));
        shapes = List.of(
                new PenSettings(
                        AppPreferences.loadShapeColor(0, CommentAnnotation.DEFAULT_COLOR),
                        AppPreferences.loadShapeWidth(0, 2.0)),
                new PenSettings(
                        AppPreferences.loadShapeColor(1, CommentAnnotation.DEFAULT_COLOR),
                        AppPreferences.loadShapeWidth(1, 2.0)),
                new PenSettings(
                        AppPreferences.loadShapeColor(2, CommentAnnotation.DEFAULT_COLOR),
                        AppPreferences.loadShapeWidth(2, 2.0)),
                new PenSettings(
                        AppPreferences.loadShapeColor(3, CommentAnnotation.DEFAULT_COLOR),
                        AppPreferences.loadShapeWidth(3, 2.0)));
    }

    /** 色から透明度を除いた不透明色（設定色はRGB、透明度は別プロパティで保持するため）。 */
    private static Color opaque(Color c) {
        return Color.color(c.getRed(), c.getGreen(), c.getBlue());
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

    /** ハイライト1〜3の独自プロパティ（index は 0 起動）。 */
    public HighlightSettings getHighlight(int index) {
        return highlights.get(index);
    }

    /** ハイライト設定を永続化する（index は 0 起動）。 */
    public void persistHighlight(int index) {
        HighlightSettings highlight = highlights.get(index);
        AppPreferences.saveHighlightSettings(index, highlight.getColor(),
                highlight.getOpacity());
    }

    /**
     * 新規ハイライトに与える色。選択中ツールがハイライトならその色、
     * それ以外ならハイライト1の色（テキスト選択右クリックの「ハイライト」用）。
     */
    public Color getHighlightColor() {
        ToolType tool = getSelectedTool();
        HighlightSettings highlight = tool.isHighlightTool()
                ? highlights.get(tool.highlightIndex())
                : highlights.get(0);
        return highlight.effectiveColor();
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

    /** 図形（直線=0, 四角=1, 円=2, 矢印=3）の独自プロパティ（index は 0 起動）。 */
    public PenSettings getShape(int index) {
        return shapes.get(index);
    }

    /** 図形設定を永続化する（index は 0 起動）。 */
    public void persistShape(int index) {
        PenSettings shape = shapes.get(index);
        AppPreferences.saveShapeSettings(index, shape.getColor(), shape.getStrokeWidth());
    }

    /** ペン1〜3の独自プロパティ（index は 0 起動: ペン1=0, ペン2=1, ペン3=2）。 */
    public PenSettings getPen(int index) {
        return pens.get(index);
    }

    /** ペン設定を永続化する（index は 0 起動）。 */
    public void persistPen(int index) {
        PenSettings pen = pens.get(index);
        AppPreferences.savePenSettings(index, pen.getColor(), pen.getStrokeWidth(),
                pen.getOpacity());
    }
}
