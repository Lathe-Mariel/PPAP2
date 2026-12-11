/*
 * SPDX-License-Identifier: Apache-2.0
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.ppap2.viewmodel;

import com.ppap2.adapter.AppPreferences;
import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.CommentIcon;
import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.LineEnding;
import com.ppap2.model.TextMemoAnnotation;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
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
    /** 「コメント」ツールの設定（新規コメントの既定色・アイコン・改修）。 */
    private final CommentSettings comment = new CommentSettings(
            AppPreferences.loadCommentColor(CommentAnnotation.DEFAULT_COLOR),
            AppPreferences.loadCommentIcon());
    /** 作成者名（コメント作成者）の既定値。 */
    public static final String DEFAULT_AUTHOR = "作成者";
    /** コメント作成者（設定ダイアログで変更・永続化。改修）。 */
    private final StringProperty author =
            new SimpleStringProperty(AppPreferences.loadAuthorName(DEFAULT_AUTHOR));
    /**
     * ページ選択・ズームのフローティングパネルを常時表示するか（改修）。
     * 設定ダイアログで変更・永続化し、各ビューアのパネルへ反映する。
     */
    private final BooleanProperty alwaysShowPagePanel =
            new SimpleBooleanProperty(AppPreferences.loadAlwaysShowPagePanel());
    /**
     * オブジェクトのコンテキストメニューに「プロパティ」を表示するか（改修）。
     * 設定ダイアログで変更・永続化する。
     */
    private final BooleanProperty showContextMenuProperties =
            new SimpleBooleanProperty(AppPreferences.loadShowContextMenuProperties());
    /** 見開き表示で1ページ目を左側に配置するか（改修）。 */
    private final BooleanProperty firstPageOnLeft =
            new SimpleBooleanProperty(AppPreferences.loadFirstPageOnLeft());
    /** Link annotation を非表示にするか（設定ダイアログで変更・永続化・改修）。 */
    private final BooleanProperty hideLinkAnnotations =
            new SimpleBooleanProperty(AppPreferences.loadHideLinkAnnotations());
    /** テキストメモの既定フォントサイズ（pt）。 */
    public static final float DEFAULT_MEMO_FONT_SIZE = 12f;
    /** テキストメモの既定行間（行の高さ＝フォントサイズ×倍率）。 */
    public static final double DEFAULT_MEMO_LINE_SPACING =
            TextMemoAnnotation.DEFAULT_LINE_SPACING;
    /** テキストメモのフォント。 */
    private final ObjectProperty<String> memoFontFamily =
            new SimpleObjectProperty<>(AppPreferences.loadMemoFontFamily(
                    TextMemoAnnotation.FONT_GOTHIC));
    /** テキストメモのフォントサイズ（pt・改修）。 */
    private final ObjectProperty<Double> memoFontSize =
            new SimpleObjectProperty<>(AppPreferences.loadMemoFontSize(
                    DEFAULT_MEMO_FONT_SIZE));
    /** テキストメモの行間（倍率・改修）。 */
    private final ObjectProperty<Double> memoLineSpacing =
            new SimpleObjectProperty<>(TextMemoAnnotation.clampLineSpacing(
                    AppPreferences.loadMemoLineSpacing(DEFAULT_MEMO_LINE_SPACING)));
    /** 青色テキストボックス判定の色相範囲（色相1・色相2・度・改修）。 */
    private final DoubleProperty blueTextHue1 =
            new SimpleDoubleProperty(AppPreferences.loadBlueTextHue1());
    private final DoubleProperty blueTextHue2 =
            new SimpleDoubleProperty(AppPreferences.loadBlueTextHue2());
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
                        AppPreferences.loadShapeWidth(3, 2.0), 1.0,
                        AppPreferences.loadShapeStartEnding(3, LineEnding.NONE),
                        AppPreferences.loadShapeEndEnding(3, LineEnding.CLOSED_ARROW)));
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

    /** 「コメント」ツールの設定（新規コメントの既定色・アイコン・改修）。 */
    public CommentSettings getComment() {
        return comment;
    }

    /** コメントツール設定を永続化する（右クリックの設定ダイアログの OK 時）。 */
    public void persistComment() {
        AppPreferences.saveCommentSettings(comment.getColor(), comment.getIcon());
    }

    /** 新規コメントに使う既定アイコン種別（改修）。 */
    public CommentIcon getCommentIcon() {
        return comment.getIcon();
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

    /** 作成者名を設定する（設定ダイアログから。改修）。空なら既定名にする。 */
    public void setAuthor(String name) {
        author.set(name == null || name.isBlank() ? DEFAULT_AUTHOR : name.strip());
    }

    /** ページフローティングパネルの常時表示設定（改修）。 */
    public BooleanProperty alwaysShowPagePanelProperty() {
        return alwaysShowPagePanel;
    }

    public boolean isAlwaysShowPagePanel() {
        return alwaysShowPagePanel.get();
    }

    public void setAlwaysShowPagePanel(boolean alwaysShow) {
        alwaysShowPagePanel.set(alwaysShow);
    }

    /** コンテキストメニューに「プロパティ」を表示するか（改修）。 */
    public boolean isShowContextMenuProperties() {
        return showContextMenuProperties.get();
    }

    public void setShowContextMenuProperties(boolean show) {
        showContextMenuProperties.set(show);
    }

    /** 見開き表示で1ページ目を左側に配置するか（改修）。 */
    public BooleanProperty firstPageOnLeftProperty() {
        return firstPageOnLeft;
    }

    public boolean isFirstPageOnLeft() {
        return firstPageOnLeft.get();
    }

    public void setFirstPageOnLeft(boolean onLeft) {
        firstPageOnLeft.set(onLeft);
    }

    /** Link annotation を非表示にするか（改修）。 */
    public BooleanProperty hideLinkAnnotationsProperty() {
        return hideLinkAnnotations;
    }

    public boolean isHideLinkAnnotations() {
        return hideLinkAnnotations.get();
    }

    public void setHideLinkAnnotations(boolean hide) {
        hideLinkAnnotations.set(hide);
    }

    public ObjectProperty<String> memoFontFamilyProperty() {
        return memoFontFamily;
    }

    public String getMemoFontFamily() {
        return memoFontFamily.get();
    }

    /** テキストメモのフォントを設定する（改修）。 */
    public void setMemoFontFamily(String family) {
        memoFontFamily.set(family == null ? TextMemoAnnotation.FONT_GOTHIC : family);
    }

    /** テキストメモのフォントサイズ（pt・改修）。 */
    public double getMemoFontSize() {
        return memoFontSize.get();
    }

    public void setMemoFontSize(double size) {
        memoFontSize.set(Math.max(6, Math.min(96, size)));
    }

    /** テキストメモの行間（倍率・改修）。 */
    public double getMemoLineSpacing() {
        return memoLineSpacing.get();
    }

    public void setMemoLineSpacing(double lineSpacing) {
        memoLineSpacing.set(TextMemoAnnotation.clampLineSpacing(lineSpacing));
    }

    /** テキストメモの既定設定（フォント・サイズ・行間）を永続化する（改修）。 */
    public void persistMemoSettings() {
        AppPreferences.saveMemoSettings(getMemoFontFamily(), getMemoFontSize(),
                getMemoLineSpacing());
    }

    /** 青色テキストボックス判定の色相1（度・改修）。 */
    public double getBlueTextHue1() {
        return blueTextHue1.get();
    }

    /** 青色テキストボックス判定の色相1を設定する（改修）。 */
    public void setBlueTextHue1(double hue) {
        blueTextHue1.set(clampHue(hue));
    }

    /** 青色テキストボックス判定の色相2（度・改修）。 */
    public double getBlueTextHue2() {
        return blueTextHue2.get();
    }

    /** 青色テキストボックス判定の色相2を設定する（改修）。 */
    public void setBlueTextHue2(double hue) {
        blueTextHue2.set(clampHue(hue));
    }

    /** 色相範囲を永続化する（改修）。 */
    public void persistBlueTextHueRange() {
        AppPreferences.saveBlueTextHueRange(getBlueTextHue1(), getBlueTextHue2());
    }

    /** 色相を 0〜360 の範囲へ丸める（改修）。 */
    private static double clampHue(double hue) {
        return Math.max(0, Math.min(360, hue));
    }

    /** 図形（直線=0, 四角=1, 円=2, 矢印=3）の独自プロパティ（index は 0 起動）。 */
    public PenSettings getShape(int index) {
        return shapes.get(index);
    }

    /** 図形設定を永続化する（index は 0 起動）。 */
    public void persistShape(int index) {
        PenSettings shape = shapes.get(index);
        AppPreferences.saveShapeSettings(index, shape.getColor(), shape.getStrokeWidth());
        AppPreferences.saveShapeEndings(index, shape.getStartEnding(), shape.getEndEnding());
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
