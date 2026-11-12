package com.ppap2.view;

import com.ppap2.viewmodel.PenSettings;

import javafx.scene.control.ButtonType;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.scene.paint.Color;
import javafx.stage.Window;

/**
 * ツール属性設定ダイアログ（ペン1〜3・直線・四角・円・矢印ボタンの右クリックで表示）。
 *
 * <p>対象ツールそれぞれの色と線幅、および不透明度（改修。ペンのみ有効）を編集する。
 * OK で確定、取消で破棄。アプリケーションのフレーム内に表示する（改修）。</p>
 */
final class PenSettingsDialog extends Dialog<ButtonType> {

    /** 不透明度の選択肢。 */
    private static final double[] OPACITY_OPTIONS = {1.0, 0.8, 0.5, 0.3};

    private final PenSettings pen;
    private final ColorPicker colorPicker;
    private final ComboBox<Double> widthBox;
    private final ComboBox<String> opacityBox;

    PenSettingsDialog(String title, PenSettings pen, Window owner) {
        this(title, pen, true, owner);
    }

    /**
     * @param withOpacity 不透明度の行を表示するか（ペンのみ true。
     *                    図形は不透明度を持たないため false を渡す）
     * @param owner       アプリケーションのウィンドウ（フレーム内に表示する）
     */
    PenSettingsDialog(String title, PenSettings pen, boolean withOpacity, Window owner) {
        this.pen = pen;
        if (owner != null) {
            initOwner(owner);
        }
        setTitle(title + "の設定");
        setHeaderText(title + (withOpacity
                ? "の色と線幅・不透明度を設定します。" : "の色と線幅を設定します。"));

        colorPicker = new ColorPicker(pen.getColor());
        colorPicker.setMaxWidth(Double.MAX_VALUE);
        widthBox = new ComboBox<>();
        widthBox.setMaxWidth(Double.MAX_VALUE);
        for (double width : new double[]{0.5, 1, 2, 3, 5, 8}) {
            widthBox.getItems().add(width);
        }
        widthBox.getSelectionModel().select((Double) pen.getStrokeWidth());
        if (widthBox.getSelectionModel().getSelectedItem() == null) {
            // 選択肢にない線幅（将来の拡張等）は既定値を代わりに表示する
            widthBox.getSelectionModel().select(2.0);
        }
        opacityBox = new ComboBox<>();
        opacityBox.setMaxWidth(Double.MAX_VALUE);
        for (double opacity : OPACITY_OPTIONS) {
            opacityBox.getItems().add((int) Math.round(opacity * 100) + "%");
        }
        // 現在値を選択（選択肢にない値の場合は100%を表示する）
        String current = (int) Math.round(pen.getOpacity() * 100) + "%";
        opacityBox.getSelectionModel().select(
                opacityBox.getItems().contains(current) ? current : "100%");

        GridPane grid = new GridPane();
        grid.setHgap(8);
        grid.setVgap(10);
        grid.addRow(0, new Label("色"), colorPicker);
        grid.addRow(1, new Label("線幅（pt）"), widthBox);
        if (withOpacity) {
            grid.addRow(2, new Label("不透明度"), opacityBox);
        }
        getDialogPane().setContent(grid);
        getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
    }

    /** 表示し、OK のときだけペン設定へ反映する。 */
    void showAndApply() {
        showAndWait().filter(button -> button == ButtonType.OK).ifPresent(button -> {
            Color color = colorPicker.getValue();
            Double width = widthBox.getValue();
            String opacityText = opacityBox.getValue();
            if (color != null) {
                pen.setColor(color);
            }
            if (width != null) {
                pen.setStrokeWidth(width);
            }
            if (opacityText != null) {
                pen.setOpacity(
                        Integer.parseInt(opacityText.replace("%", "")) / 100.0);
            }
        });
    }
}
