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

import com.ppap2.model.TextMemoAnnotation;
import com.ppap2.viewmodel.ToolPanelViewModel;

import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

/**
 * テキスト設定ダイアログ（改修: 「テキスト」ボタン右クリックで表示）。
 *
 * <p>新規テキストメモのフォント・フォントサイズ・行間を設定する。
 * OK で確定、取消で破棄。アプリケーションのフレーム内に表示する。</p>
 */
final class TextSettingsDialog extends Dialog<ButtonType> {

    /** フォントサイズの選択肢（pt）。 */
    private static final Double[] FONT_SIZES = {
        8.0, 9.0, 10.0, 10.5, 11.0, 12.0, 14.0, 16.0, 18.0, 20.0, 24.0, 28.0, 32.0, 36.0, 48.0
    };
    /** 行間（行の高さ＝フォントサイズ×倍率）の選択肢。 */
    private static final Double[] LINE_SPACINGS = {
        1.0, 1.15, 1.25, 1.3, 1.5, 1.75, 2.0, 2.5
    };

    private final ToolPanelViewModel tools;
    private final ComboBox<String> fontBox;
    private final ComboBox<Double> sizeBox;
    private final ComboBox<Double> lineSpacingBox;

    TextSettingsDialog(String title, ToolPanelViewModel tools, Window owner) {
        this.tools = tools;
        if (owner != null) {
            initOwner(owner);
        }
        setTitle(title + "の設定");
        setHeaderText("新規テキストのフォント・サイズ・行間を設定します。");

        fontBox = new ComboBox<>();
        fontBox.getItems().addAll("ゴシック", "明朝");
        fontBox.getSelectionModel().select(TextMemoAnnotation.FONT_MINCHO.equals(
                tools.getMemoFontFamily()) ? "明朝" : "ゴシック");
        fontBox.setMaxWidth(Double.MAX_VALUE);

        sizeBox = new ComboBox<>();
        sizeBox.getItems().addAll(FONT_SIZES);
        // 保存値が選択肢にない場合も現在値を表示できるよう追加する
        if (!sizeBox.getItems().contains(tools.getMemoFontSize())) {
            sizeBox.getItems().add(tools.getMemoFontSize());
        }
        sizeBox.getSelectionModel().select((Double) tools.getMemoFontSize());
        sizeBox.setMaxWidth(Double.MAX_VALUE);

        lineSpacingBox = new ComboBox<>();
        lineSpacingBox.getItems().addAll(LINE_SPACINGS);
        if (!lineSpacingBox.getItems().contains(tools.getMemoLineSpacing())) {
            lineSpacingBox.getItems().add(tools.getMemoLineSpacing());
        }
        lineSpacingBox.getSelectionModel().select((Double) tools.getMemoLineSpacing());
        lineSpacingBox.setMaxWidth(Double.MAX_VALUE);

        GridPane grid = new GridPane();
        grid.setHgap(8);
        grid.setVgap(10);
        grid.addRow(0, new Label("フォント"), fontBox);
        grid.addRow(1, new Label("フォントサイズ（pt）"), sizeBox);
        grid.addRow(2, new Label("行間（倍）"), lineSpacingBox);
        getDialogPane().setContent(grid);
        getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
    }

    /** 表示し、OK のときだけテキスト設定へ反映する。 */
    void showAndApply() {
        showAndWait().filter(button -> button == ButtonType.OK).ifPresent(button -> {
            tools.setMemoFontFamily("明朝".equals(fontBox.getValue())
                    ? TextMemoAnnotation.FONT_MINCHO : TextMemoAnnotation.FONT_GOTHIC);
            Double size = sizeBox.getValue();
            if (size != null) {
                tools.setMemoFontSize(size);
            }
            Double lineSpacing = lineSpacingBox.getValue();
            if (lineSpacing != null) {
                tools.setMemoLineSpacing(lineSpacing);
            }
        });
    }
}
