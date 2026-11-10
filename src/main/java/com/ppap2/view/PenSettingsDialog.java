package com.ppap2.view;

import com.ppap2.viewmodel.PenSettings;

import javafx.scene.control.ButtonType;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.scene.paint.Color;

/**
 * ペン設定ダイアログ（改修: ペンボタン右クリックで表示）。
 *
 * <p>ペン1〜3それぞれの色と線幅を編集する。OK で確定、取消で破棄。</p>
 */
final class PenSettingsDialog extends Dialog<ButtonType> {

    private final PenSettings pen;
    private final ColorPicker colorPicker;
    private final ComboBox<Double> widthBox;

    PenSettingsDialog(String title, PenSettings pen) {
        this.pen = pen;
        setTitle(title + "の設定");
        setHeaderText(title + "の色と線幅を設定します。");

        colorPicker = new ColorPicker(pen.getColor());
        colorPicker.setMaxWidth(Double.MAX_VALUE);
        widthBox = new ComboBox<>();
        widthBox.setMaxWidth(Double.MAX_VALUE);
        for (double width : new double[]{1, 2, 3, 5}) {
            widthBox.getItems().add(width);
        }
        widthBox.getSelectionModel().select((Double) pen.getStrokeWidth());
        if (widthBox.getSelectionModel().getSelectedItem() == null) {
            // 選択肢にない線幅（将来の拡張等）は既定値を代わりに表示する
            widthBox.getSelectionModel().select(2.0);
        }

        GridPane grid = new GridPane();
        grid.setHgap(8);
        grid.setVgap(10);
        grid.addRow(0, new Label("色"), colorPicker);
        grid.addRow(1, new Label("線幅（pt）"), widthBox);
        getDialogPane().setContent(grid);
        getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
    }

    /** 表示し、OK のときだけペン設定へ反映する。 */
    void showAndApply() {
        showAndWait().filter(button -> button == ButtonType.OK).ifPresent(button -> {
            Color color = colorPicker.getValue();
            Double width = widthBox.getValue();
            if (color != null) {
                pen.setColor(color);
            }
            if (width != null) {
                pen.setStrokeWidth(width);
            }
        });
    }
}
