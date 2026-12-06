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

package com.ppap2.view;

import com.ppap2.viewmodel.ToolPanelViewModel;
import com.ppap2.viewmodel.ToolType;
import com.ppap2.viewmodel.UndoRedoViewModel;

import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

/**
 * 左側のツールパネル。ツール選択（選択/コメント/テキストメモ/ハイライト1〜3/ペン/
 * 図形/画像）。ハイライト・ペン・図形・テキストメモ・コメントはボタン右クリックで
 * 設定ダイアログを開き、
 * ハイライトボタンは設定色に着色したマーカーアイコン、ペンボタンは設定色に着色した
 * ペンアイコンを表示する。
 * 末尾に Undo/Redo ボタンを置く
 * （編集メニューの「元に戻す/やり直す」・Ctrl+Z / Ctrl+Y と同じ UndoRedoViewModel に紐づく）。
 */
public final class ToolPanelView {

    /** ボタンに表示するアイコンの幅・高さ (px)。元画像と同サイズ。 */
    private static final double ICON_SIZE = 40;
    /** アイコンボタンのパディング (px・1辺)。 */
    private static final double ICON_PADDING = 2;
    /** ボタンの枠線の幅 (px・1辺)。 */
    private static final double BUTTON_BORDER = 2;
    /** パネルの外周パディング (px・1辺)。ボタン外側の余白。 */
    private static final double PANEL_PADDING = 2;
    /** ツールパネルの幅 (px) = ボタン幅 (アイコン+パディング+枠線) + 外周パディング×2。 */
    private static final double PANEL_WIDTH =
            ICON_SIZE + ICON_PADDING * 2 + BUTTON_BORDER * 2 + PANEL_PADDING * 2;

    private final VBox root = new VBox();
    private final ToolPanelViewModel vm;
    private final UndoRedoViewModel undoRedo;
    private final ToggleGroup toolGroup = new ToggleGroup();

    public ToolPanelView(ToolPanelViewModel vm, UndoRedoViewModel undoRedo) {
        this.vm = vm;
        this.undoRedo = undoRedo;
        root.getStyleClass().add("tool-panel");
        // ボタンの外側に2pxの余白を置く。幅は固定 (pref=min=max=52px)。
        // ウィンドウ幅を狭めてもビューアなど他のペーンが先に縮み、
        // ツールパネルの幅は常に維持される。
        root.setPadding(new javafx.geometry.Insets(PANEL_PADDING));
        root.setPrefWidth(PANEL_WIDTH);
        root.setMinWidth(PANEL_WIDTH);
        root.setMaxWidth(PANEL_WIDTH);

        for (ToolType tool : ToolType.values()) {
            ToggleButton button = new ToggleButton(tool.getLabel());
            // 選択・投げ縄・直線・四角・円・コメント・テキスト選択・テキストメモ
            // ボタンはテキストの代わりにアイコン画像を表示する
            if (tool == ToolType.SELECT) {
                styleWithIcon(button, "選択", "/image/select_icon.png");
            } else if (tool == ToolType.LASSO) {
                styleWithIcon(button, "投げ縄選択", "/image/rope_icon.png");
            } else if (tool == ToolType.LINE) {
                styleWithIcon(button, "直線", "/image/line_icon.png");
            } else if (tool == ToolType.SQUARE) {
                styleWithIcon(button, "四角", "/image/square_icon.png");
            } else if (tool == ToolType.CIRCLE) {
                styleWithIcon(button, "円", "/image/circle_icon.png");
            } else if (tool == ToolType.COMMENT) {
                styleWithIcon(button, "コメント", "/image/comment_icon.png");
            } else if (tool == ToolType.TEXT_SELECT) {
                styleWithIcon(button, "テキスト選択", "/image/selecttext_icon.png");
            } else if (tool == ToolType.TEXT_MEMO) {
                styleWithIcon(button, "テキスト", "/image/text_icon.png");
            } else if (tool == ToolType.IMAGE) {
                // 改修: 画像ボタンもテキストの代わりにアイコン画像を表示する
                styleWithIcon(button, "画像", "/image/picture_icon.png");
            }
            button.getStyleClass().add("tool-button");
            // 改修: 選択・投げ縄・テキスト選択ツールは薄い色の背景にする
            if (tool == ToolType.SELECT || tool == ToolType.LASSO
                    || tool == ToolType.TEXT_SELECT) {
                button.getStyleClass().add("tool-button-light");
            }
            button.setToggleGroup(toolGroup);
            button.setUserData(tool);
            button.setMaxWidth(Double.MAX_VALUE);
            button.setSelected(vm.getSelectedTool() == tool);
            button.setOnAction(e -> {
                vm.setSelectedTool(tool);
                // 選択中ボタンの再クリックで選択解除された場合も選択状態を維持する
                button.setSelected(true);
            });
            // ペンボタン右クリック → ペン設定ダイアログ
            // ハイライトボタン右クリック → ハイライト設定ダイアログ
            button.setOnContextMenuRequested(e -> {
                if (tool.isPenTool()) {
                    new PenSettingsDialog(tool.getLabel(),
                            vm.getPen(tool.penIndex()),
                            button.getScene().getWindow()).showAndApply();
                    // 取消の場合は値が変わらないため、そのまま保存しても無害
                    vm.persistPen(tool.penIndex());
                    e.consume();
                } else if (tool.isHighlightTool()) {
                    new HighlightSettingsDialog(tool.getLabel(),
                            vm.getHighlight(tool.highlightIndex()),
                            button.getScene().getWindow()).showAndApply();
                    vm.persistHighlight(tool.highlightIndex());
                    e.consume();
                } else if (tool.isShapeTool()) {
                    // 図形（直線・四角・円・矢印）も右クリックで属性（色・線幅）を編集
                    // 矢印は始点・終点の形状も設定する
                    new PenSettingsDialog(tool.getLabel(),
                            vm.getShape(tool.shapeIndex()), false,
                            tool == ToolType.ARROW,
                            button.getScene().getWindow()).showAndApply();
                    // 取消の場合は値が変わらないため、そのまま保存しても無害
                    vm.persistShape(tool.shapeIndex());
                    e.consume();
                } else if (tool == ToolType.TEXT_MEMO) {
                    // 改修: 「テキスト」ボタン右クリック → テキスト設定（フォント・サイズ・行間）
                    new TextSettingsDialog("テキスト", vm,
                            button.getScene().getWindow()).showAndApply();
                    // 取消の場合は値が変わらないため、そのまま保存しても無害
                    vm.persistMemoSettings();
                    e.consume();
                } else if (tool == ToolType.COMMENT) {
                    // 改修: 「コメント」ボタン右クリック → コメント設定（色・アイコン種別）
                    new CommentSettingsDialog("コメント", vm.getComment(),
                            button.getScene().getWindow()).showAndApply();
                    // 取消の場合は値が変わらないため、そのまま保存しても無害
                    vm.persistComment();
                    e.consume();
                }
            });
            // ハイライト1〜3はテキストと ■ の代わりに、設定色に着色したマーカーアイコンを表示する
            // ペン1〜3も同様に、設定色に着色したペンアイコンを表示する
            if (tool.isHighlightTool()) {
                styleWithTintedIcon(button, tool.getLabel(), "/image/marker_icon.png",
                        vm.getHighlight(tool.highlightIndex()).colorProperty());
            } else if (tool.isPenTool()) {
                styleWithTintedIcon(button, tool.getLabel(), "/image/pen_icon.png",
                        vm.getPen(tool.penIndex()).colorProperty());
            }
            root.getChildren().add(button);
        }
        // モデル由来のツール変更へ追従する。ボタンの onAction もモデルを経由するため、
        // クリック・外部起源（オブジェクト作成後のSELECT復帰等）の両方をここで同期できる。
        // ※ グループの selectedToggle リスナーではクリック確定前の古いモデル値を見て
        //    直前の選択へ戻してしまい、1クリックで選択できなくなるため使わない。
        vm.selectedToolProperty().addListener((o, ov, nv) -> {
            for (Node child : root.getChildren()) {
                if (child instanceof ToggleButton tb && tb.getUserData() == nv) {
                    tb.setSelected(true);
                }
            }
        });

        // Xeyesボタン（改修）: 他のツールボタンとは連携しない単独のON/OFFボタン
        // （チェックボックス的な動作。ToggleGroupに入れないため選択状態が独立）。
        // ONでマウスカーソルが2倍サイズになる（XeyesCursor 参照）
        ToggleButton xeyesButton = new ToggleButton();
        xeyesButton.getStyleClass().add("tool-button");
        xeyesButton.getStyleClass().add("tool-icon-button");
        xeyesButton.setText("");
        XeyesNode eyes = new XeyesNode(ICON_SIZE);
        eyes.installTracking();
        xeyesButton.setGraphic(eyes);
        xeyesButton.setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY);
        xeyesButton.setTooltip(new javafx.scene.control.Tooltip("Xeyes"));
        xeyesButton.setMaxWidth(Double.MAX_VALUE);
        xeyesButton.selectedProperty().bindBidirectional(XeyesCursor.activeProperty());
        root.getChildren().add(xeyesButton);

        // Undo ボタン（Undo機能に紐づく。戻せる操作が無いときは無効化）
        Button undoButton = new Button("Undo");
        undoButton.getStyleClass().add("tool-button");
        undoButton.setMaxWidth(Double.MAX_VALUE);
        undoButton.disableProperty().bind(undoRedo.canUndoProperty().not());
        undoButton.setOnAction(e -> undoRedo.undo());
        undoButton.setTooltip(new javafx.scene.control.Tooltip(
                "最後の編集を元に戻す (Ctrl+Z)"));

        // Redo ボタン（Redo機能に紐づく。やり直せる操作が無いときは無効化）
        Button redoButton = new Button("Redo");
        redoButton.getStyleClass().add("tool-button");
        redoButton.setMaxWidth(Double.MAX_VALUE);
        redoButton.disableProperty().bind(undoRedo.canRedoProperty().not());
        redoButton.setOnAction(e -> undoRedo.redo());
        redoButton.setTooltip(new javafx.scene.control.Tooltip(
                "元に戻した編集をやり直す (Ctrl+Y)"));

        root.getChildren().addAll(separator(), undoButton, redoButton);

        // メモのフォント・サイズ・行間はツールパネルには表示しない（改修）。
        // 新規メモの既定値は「テキスト」ボタン右クリックの設定ダイアログで変更・
        // 永続化でき、個々のメモの属性はメモの右クリックメニューで変更する。
    }

    /** ボタンをテキストの代わりにアイコン画像のみで表示する（パディングなしで最大化）。 */
    private static void styleWithIcon(ToggleButton button, String tooltip, String resource) {
        button.getStyleClass().add("tool-icon-button");
        javafx.scene.image.ImageView view = new javafx.scene.image.ImageView(
                new javafx.scene.image.Image(
                        ToolPanelView.class.getResourceAsStream(resource)));
        view.setFitWidth(ICON_SIZE);
        view.setFitHeight(ICON_SIZE);
        view.setPreserveRatio(true);
        button.setText("");
        button.setGraphic(view);
        button.setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY);
        button.setTooltip(new javafx.scene.control.Tooltip(tooltip));
    }

    /** 着色のベースとなる元画像（緑部分を含むアイコン）のキャッシュ（リソースパス → 画像）。 */
    private static final java.util.Map<String, java.awt.image.BufferedImage> tintBaseCache =
            new java.util.HashMap<>();

    /** ハイライト・ペンボタンに、設定色へ着色したアイコンを表示する（設定変更でリアルタイム更新）。 */
    private void styleWithTintedIcon(ToggleButton button, String label, String resource,
            javafx.beans.property.ObjectProperty<Color> colorProperty) {
        button.getStyleClass().add("tool-icon-button");
        javafx.scene.image.ImageView view = new javafx.scene.image.ImageView();
        view.setFitWidth(ICON_SIZE);
        view.setFitHeight(ICON_SIZE);
        view.setPreserveRatio(true);
        updateTintedIcon(view, resource, colorProperty.get());
        button.setText("");
        button.setGraphic(view);
        button.setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY);
        button.setTooltip(new javafx.scene.control.Tooltip(label));
        colorProperty.addListener((o, ov, nv) -> updateTintedIcon(view, resource, nv));
    }

    /** 元画像を指定色に着色した画像を生成して ImageView へ設定する。 */
    private static void updateTintedIcon(javafx.scene.image.ImageView view, String resource,
            Color color) {
        java.awt.image.BufferedImage base = tintBaseCache.computeIfAbsent(resource, r -> {
            try {
                return javax.imageio.ImageIO.read(ToolPanelView.class.getResource(r));
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
        view.setImage(javafx.embed.swing.SwingFXUtils.toFXImage(
                tintMarkerIcon(base, color), null));
    }

    /**
     * アイコン（緑部分を含む元画像）を指定色に着色する。元画像のうち緑色の部分
     * （色相が緑の範囲内で彩度を持つピクセル）だけを対象とし、色相・彩度を設定色の
     * ものへ置き換えて明度と透過はそのまま保つ。
     * 背景・グレー・黒い輪郭など緑以外の部分は変更しない。
     */
    private static java.awt.image.BufferedImage tintMarkerIcon(
            java.awt.image.BufferedImage source, Color color) {
        // 元画像の緑は色相 0.382 (約138°)。前後の余裕を持たせた範囲を「緑」と判定する
        // （アンチエイリアスで色相がずれた中間色も取り込むため）。
        final float greenHueMin = 0.28f;
        final float greenHueMax = 0.48f;
        final float minSaturation = 0.1f;
        float[] target = java.awt.Color.RGBtoHSB(
                (int) Math.round(color.getRed() * 255),
                (int) Math.round(color.getGreen() * 255),
                (int) Math.round(color.getBlue() * 255), null);
        java.awt.image.BufferedImage result = new java.awt.image.BufferedImage(
                source.getWidth(), source.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < source.getHeight(); y++) {
            for (int x = 0; x < source.getWidth(); x++) {
                int argb = source.getRGB(x, y);
                int alpha = argb >>> 24;
                if (alpha == 0) {
                    continue;
                }
                float[] src = java.awt.Color.RGBtoHSB(
                        (argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF, argb & 0xFF, null);
                if (src[1] < minSaturation || src[0] < greenHueMin || src[0] > greenHueMax) {
                    // 緑以外（背景・輪郭など）は元のピクセルをそのまま残す
                    result.setRGB(x, y, argb);
                    continue;
                }
                int rgb = java.awt.Color.HSBtoRGB(target[0], target[1], src[2]);
                result.setRGB(x, y, (alpha << 24) | (rgb & 0x00FFFFFF));
            }
        }
        return result;
    }

    private javafx.scene.layout.Region separator() {
        javafx.scene.layout.Region separator = new javafx.scene.layout.Region();
        separator.getStyleClass().add("tool-separator");
        separator.setPrefHeight(10);
        return separator;
    }

    public Node getNode() {
        return root;
    }
}
