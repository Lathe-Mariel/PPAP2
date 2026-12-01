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

import java.util.function.Consumer;

import javafx.application.Platform;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.TextArea;
import javafx.stage.Window;

/**
 * ポップアップノートの編集ダイアログ（改修）。
 *
 * <p>ハイライト・直線・四角・円のコンテキストメニュー「ポップアップノート」から開き、
 * OK で入力内容を反映する（呼び出し側で 1 Undo のコマンドとして登録する）。</p>
 */
final class PopupNoteDialog {

    private PopupNoteDialog() {
    }

    /** 現在のノートを編集し、OK のときだけ {@code onApply} を呼ぶ。 */
    static void show(String note, Consumer<String> onApply) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("ポップアップノート");
        dialog.setHeaderText(null);
        TextArea area = new TextArea(note == null ? "" : note);
        area.setWrapText(true);
        area.setPrefRowCount(6);
        area.setPrefColumnCount(40);
        dialog.getDialogPane().setContent(area);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        // ダイアログ表示直後は既定ボタン等にフォーカスが移るため、
        // 表示後に改めてテキストエリアへフォーカスを当てる（改修）。
        dialog.setOnShown(e -> Platform.runLater(() -> Platform.runLater(() -> {
            area.requestFocus();
            area.positionCaret(area.getText().length());
        })));
        // ContextMenu の PopupWindow ではなく、メインウィンドウ（Stage）を所有者にする
        Window owner = Window.getWindows().stream()
                .filter(window -> window instanceof javafx.stage.Stage)
                .filter(Window::isFocused)
                .findFirst()
                .orElse(null);
        if (owner != null) {
            dialog.initOwner(owner);
        }
        dialog.showAndWait()
                .filter(button -> button == ButtonType.OK)
                .ifPresent(button -> onApply.accept(area.getText()));
    }
}
