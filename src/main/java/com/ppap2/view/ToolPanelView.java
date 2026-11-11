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
 * 図形/消しゴム/画像）。ハイライト・ペン・図形はボタン右クリックで設定ダイアログを開き、
 * ハイライト・ペンボタンは設定色の ■ を表示する。末尾に Undo/Redo ボタンを置く
 * （編集メニューの「元に戻す/やり直す」・Ctrl+Z / Ctrl+Y と同じ UndoRedoViewModel に紐づく）。
 */
public final class ToolPanelView {

    private final VBox root = new VBox();
    private final ToolPanelViewModel vm;
    private final UndoRedoViewModel undoRedo;
    private final ToggleGroup toolGroup = new ToggleGroup();

    public ToolPanelView(ToolPanelViewModel vm, UndoRedoViewModel undoRedo) {
        this.vm = vm;
        this.undoRedo = undoRedo;
        root.getStyleClass().add("tool-panel");
        root.setPrefWidth(78);

        for (ToolType tool : ToolType.values()) {
            ToggleButton button = new ToggleButton(tool.getLabel());
            button.getStyleClass().add("tool-button");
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
                            vm.getPen(tool.penIndex())).showAndApply();
                    // 取消の場合は値が変わらないため、そのまま保存しても無害
                    vm.persistPen(tool.penIndex());
                    e.consume();
                } else if (tool.isHighlightTool()) {
                    new HighlightSettingsDialog(tool.getLabel(),
                            vm.getHighlight(tool.highlightIndex())).showAndApply();
                    vm.persistHighlight(tool.highlightIndex());
                    e.consume();
                } else if (tool.isShapeTool()) {
                    // 図形（直線・四角・円・矢印）も右クリックで属性（色・線幅）を編集
                    new PenSettingsDialog(tool.getLabel(),
                            vm.getShape(tool.shapeIndex()), false).showAndApply();
                    // 取消の場合は値が変わらないため、そのまま保存しても無害
                    vm.persistShape(tool.shapeIndex());
                    e.consume();
                }
            });
            // ハイライト・ペンボタンは設定色の ■ をラベル上部に表示する
            if (tool.isHighlightTool()) {
                styleWithColorSwatch(button,
                        vm.getHighlight(tool.highlightIndex()).colorProperty());
            } else if (tool.isPenTool()) {
                styleWithColorSwatch(button,
                        vm.getPen(tool.penIndex()).colorProperty());
            }
            root.getChildren().add(button);
        }
        // モデル由来のツール変更へ追従する。ボタンの onAction もモデルを経由するため、
        // クリック・外部起源（校正指示作成後のSELECT復帰等）の両方をここで同期できる。
        // ※ グループの selectedToggle リスナーではクリック確定前の古いモデル値を見て
        //    直前の選択へ戻してしまい、1クリックで選択できなくなるため使わない。
        vm.selectedToolProperty().addListener((o, ov, nv) -> {
            for (Node child : root.getChildren()) {
                if (child instanceof ToggleButton tb && tb.getUserData() == nv) {
                    tb.setSelected(true);
                }
            }
        });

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

        // メモのフォントはツールパネルには表示しない (改修.txt)。
        // 新規メモの既定フォントは ToolPanelViewModel.memoFontFamily の初期値、
        // 個々のメモのフォントはメモの右クリックメニューで変更する。
    }

    /** ボタンに設定色の ■ を表示する（設定変更でリアルタイム更新）。 */
    private void styleWithColorSwatch(ToggleButton button,
            javafx.beans.property.ObjectProperty<Color> colorProperty) {
        javafx.scene.layout.Region square = new javafx.scene.layout.Region();
        square.getStyleClass().add("color-swatch");
        updateSwatchColor(square, colorProperty.get());
        button.setGraphic(square);
        button.setContentDisplay(javafx.scene.control.ContentDisplay.TOP);
        colorProperty.addListener((o, ov, nv) -> updateSwatchColor(square, nv));
    }

    private static void updateSwatchColor(javafx.scene.layout.Region square, Color color) {
        square.setStyle("-fx-background-color: " + toRgb(color) + ";");
    }

    private javafx.scene.layout.Region separator() {
        javafx.scene.layout.Region separator = new javafx.scene.layout.Region();
        separator.getStyleClass().add("tool-separator");
        separator.setPrefHeight(10);
        return separator;
    }

    private static String toRgb(Color c) {
        return "rgb(" + (int) Math.round(c.getRed() * 255) + ","
                + (int) Math.round(c.getGreen() * 255) + ","
                + (int) Math.round(c.getBlue() * 255) + ")";
    }

    public Node getNode() {
        return root;
    }
}
