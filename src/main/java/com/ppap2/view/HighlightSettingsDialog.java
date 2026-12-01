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

import com.ppap2.viewmodel.HighlightSettings;

import javafx.scene.control.ButtonType;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

/**
 * ハイライト設定ダイアログ（改修: ハイライトボタン右クリックで表示）。
 *
 * <p>ハイライト1〜3それぞれの色と透明度を編集する。OK で確定、取消で破棄。
 * アプリケーションのフレーム内に表示する（改修）。</p>
 */
final class HighlightSettingsDialog extends Dialog<ButtonType> {

    private static final double[] OPACITY_CHOICES = {0.20, 0.30, 0.40, 0.50, 0.60, 0.70};

    private final HighlightSettings highlight;
    private final ColorPicker colorPicker;
    private final ComboBox<Double> opacityBox;

    HighlightSettingsDialog(String title, HighlightSettings highlight, Window owner) {
        this.highlight = highlight;
        if (owner != null) {
            initOwner(owner);
        }
        setTitle(title + "の設定");
        setHeaderText(title + "の色と透明度を設定します。");

        colorPicker = new ColorPicker(highlight.getColor());
        colorPicker.setMaxWidth(Double.MAX_VALUE);
        opacityBox = new ComboBox<>();
        opacityBox.setMaxWidth(Double.MAX_VALUE);
        for (double opacity : OPACITY_CHOICES) {
            opacityBox.getItems().add(opacity);
        }
        opacityBox.getSelectionModel().select((Double) highlight.getOpacity());
        if (opacityBox.getSelectionModel().getSelectedItem() == null) {
            // 選択肢にない透明度（将来の拡張等）は既定値を代わりに表示する
            opacityBox.getSelectionModel().select(0.40);
        }

        GridPane grid = new GridPane();
        grid.setHgap(8);
        grid.setVgap(10);
        grid.addRow(0, new Label("色"), colorPicker);
        grid.addRow(1, new Label("透明度"), opacityBox);
        getDialogPane().setContent(grid);
        getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
    }

    /** 表示し、OK のときだけハイライト設定へ反映する。 */
    void showAndApply() {
        showAndWait().filter(button -> button == ButtonType.OK).ifPresent(button -> {
            javafx.scene.paint.Color color = colorPicker.getValue();
            Double opacity = opacityBox.getValue();
            if (color != null) {
                highlight.setColor(color);
            }
            if (opacity != null) {
                highlight.setOpacity(opacity);
            }
        });
    }
}
