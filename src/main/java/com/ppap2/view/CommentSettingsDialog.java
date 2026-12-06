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

import com.ppap2.model.CommentIcon;
import com.ppap2.viewmodel.CommentSettings;

import javafx.scene.control.ButtonType;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;
import javafx.util.StringConverter;

/**
 * 「コメント」ツールの設定ダイアログ（改修: コメントボタン右クリックで表示）。
 *
 * <p>新規コメントの既定色とアイコン種別（Acrobat の「アイコン」に合わせた
 * コメント／キー／ノート／ヘルプ／新規段落／段落／挿入）を設定する。
 * OK で確定、取消で破棄。アプリケーションのフレーム内に表示する。</p>
 */
final class CommentSettingsDialog extends Dialog<ButtonType> {

    private final CommentSettings settings;
    private final ColorPicker colorPicker;
    private final ComboBox<CommentIcon> iconBox;

    CommentSettingsDialog(String title, CommentSettings settings, Window owner) {
        this.settings = settings;
        if (owner != null) {
            initOwner(owner);
        }
        setTitle(title + "の設定");
        setHeaderText("新規コメントの色とアイコンを設定します。");

        colorPicker = new ColorPicker(settings.getColor());
        colorPicker.setMaxWidth(Double.MAX_VALUE);

        iconBox = new ComboBox<>();
        iconBox.getItems().setAll(CommentIcon.values());
        iconBox.setValue(settings.getIcon());
        iconBox.setMaxWidth(Double.MAX_VALUE);
        iconBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(CommentIcon icon) {
                return icon == null ? "" : icon.getGlyph() + " " + icon.getLabel();
            }

            @Override
            public CommentIcon fromString(String text) {
                return settings.getIcon();
            }
        });

        GridPane grid = new GridPane();
        grid.setHgap(8);
        grid.setVgap(10);
        grid.addRow(0, new Label("色"), colorPicker);
        grid.addRow(1, new Label("アイコン"), iconBox);
        getDialogPane().setContent(grid);
        getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
    }

    /** 表示し、OK のときだけコメントツール設定へ反映する。 */
    void showAndApply() {
        showAndWait().filter(button -> button == ButtonType.OK).ifPresent(button -> {
            if (colorPicker.getValue() != null) {
                settings.setColor(colorPicker.getValue());
            }
            if (iconBox.getValue() != null) {
                settings.setIcon(iconBox.getValue());
            }
        });
    }
}
