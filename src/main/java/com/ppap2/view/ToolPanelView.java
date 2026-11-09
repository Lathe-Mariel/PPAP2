package com.ppap2.view;

import com.ppap2.model.HighlightAnnotation;
import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.viewmodel.ToolPanelViewModel;
import com.ppap2.viewmodel.ToolType;

import javafx.beans.value.ChangeListener;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

/**
 * 左側のツールパネル。ツール選択（選択/コメント/テキストメモ/ハイライト/ペン/図形/
 * 消しゴム/画像）と作成時の色・作成者・フォント・線幅を設定する。
 */
public final class ToolPanelView {

    private final VBox root = new VBox();
    private final ToolPanelViewModel vm;
    private final ToggleGroup toolGroup = new ToggleGroup();

    public ToolPanelView(ToolPanelViewModel vm) {
        this.vm = vm;
        root.getStyleClass().add("tool-panel");
        root.setPrefWidth(148);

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

        Label authorLabel = new Label("作成者");
        authorLabel.getStyleClass().add("panel-label");
        javafx.scene.control.TextField authorField = new javafx.scene.control.TextField();
        authorField.getStyleClass().add("tool-author-field");
        authorField.textProperty().bindBidirectional(vm.authorProperty());

        Label colorLabel = new Label("色（コメント・メモ）");
        colorLabel.getStyleClass().add("panel-label");
        ColorPicker colorPicker = new ColorPicker(vm.getColor());
        colorPicker.getStyleClass().add("tool-color-picker");
        colorPicker.setMaxWidth(Double.MAX_VALUE);
        colorPicker.valueProperty().bindBidirectional(vm.colorProperty());

        Label highlightLabel = new Label("ハイライト色");
        highlightLabel.getStyleClass().add("panel-label");
        root.getChildren().addAll(separator(), authorLabel, authorField,
                separator(), colorLabel, colorPicker,
                separator(), highlightLabel, buildHighlightColors());

        Label fontLabel = new Label("メモのフォント");
        fontLabel.getStyleClass().add("panel-label");
        root.getChildren().addAll(separator(), fontLabel, buildFontButtons());

        Label widthLabel = new Label("線幅（ペン・図形）");
        widthLabel.getStyleClass().add("panel-label");
        javafx.scene.control.ComboBox<Double> widthBox = new javafx.scene.control.ComboBox<>();
        widthBox.getStyleClass().add("tool-width-box");
        widthBox.setMaxWidth(Double.MAX_VALUE);
        for (double width : new double[]{1, 2, 3, 5}) {
            widthBox.getItems().add(width);
        }
        widthBox.getSelectionModel().select(vm.getStrokeWidth());
        widthBox.valueProperty().addListener((o, ov, nv) -> {
            if (nv != null) {
                vm.setStrokeWidth(nv);
            }
        });
        vm.strokeWidthProperty().addListener((o, ov, nv) -> {
            if (nv != null && !nv.equals(widthBox.getSelectionModel().getSelectedItem())) {
                widthBox.getSelectionModel().select(nv.doubleValue());
            }
        });
        root.getChildren().addAll(separator(), widthLabel, widthBox);
    }

    private Node buildHighlightColors() {
        HBox box = new HBox(4);
        box.getStyleClass().add("swatch-box");
        Color[] colors = {HighlightAnnotation.YELLOW, HighlightAnnotation.GREEN,
                HighlightAnnotation.BLUE, HighlightAnnotation.PINK};
        ToggleGroup group = new ToggleGroup();
        for (Color color : colors) {
            ToggleButton swatch = new ToggleButton();
            swatch.getStyleClass().add("color-swatch");
            swatch.setToggleGroup(group);
            swatch.setStyle("-fx-background-color: " + toRgb(color) + ";");
            swatch.setSelected(color.equals(vm.getHighlightColor()));
            swatch.setOnAction(e -> vm.highlightColorProperty().set(color));
            box.getChildren().add(swatch);
        }
        ChangeListener<Object> sync = (o, ov, nv) -> {
            int i = 0;
            for (Node child : box.getChildren()) {
                ToggleButton swatch = (ToggleButton) child;
                swatch.setSelected(colors[i].equals(vm.getHighlightColor()));
                i++;
            }
        };
        vm.highlightColorProperty().addListener(sync);
        return box;
    }

    private Node buildFontButtons() {
        HBox box = new HBox(4);
        ToggleGroup group = new ToggleGroup();
        ToggleButton gothic = new ToggleButton("ゴシック");
        ToggleButton mincho = new ToggleButton("明朝");
        gothic.getStyleClass().add("font-toggle");
        mincho.getStyleClass().add("font-toggle");
        gothic.setToggleGroup(group);
        mincho.setToggleGroup(group);
        gothic.setSelected(TextMemoAnnotation.FONT_GOTHIC.equals(vm.getMemoFontFamily()));
        mincho.setSelected(TextMemoAnnotation.FONT_MINCHO.equals(vm.getMemoFontFamily()));
        gothic.setOnAction(e -> vm.memoFontFamilyProperty().set(TextMemoAnnotation.FONT_GOTHIC));
        mincho.setOnAction(e -> vm.memoFontFamilyProperty().set(TextMemoAnnotation.FONT_MINCHO));
        vm.memoFontFamilyProperty().addListener((o, ov, nv) -> {
            gothic.setSelected(TextMemoAnnotation.FONT_GOTHIC.equals(nv));
            mincho.setSelected(TextMemoAnnotation.FONT_MINCHO.equals(nv));
        });
        box.getChildren().addAll(gothic, mincho);
        return box;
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
