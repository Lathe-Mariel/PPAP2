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

import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

/**
 * 右サイドパネルのタイトル行ヘルパー（改修）。
 *
 * <p>パネル右上に「×」閉じボタンを置く。onClose にはメニューの
 * CheckMenuItem を非選択にする処理を渡す（表示切替の経路は既存の
 * updateRightPanel に一本化する）。</p>
 */
final class PanelHeader {

    private PanelHeader() {
    }

    /** タイトル付きのタイトル行（タイトル + 右上の「×」閉じボタン）。 */
    static HBox titleRow(String title, Runnable onClose) {
        Label label = new Label(title);
        label.getStyleClass().add("panel-title");
        return titleRow(label, onClose);
    }

    /**
     * 既存のタイトルラベルを使ったタイトル行（改修）。
     * 件数表示などでバインド済みのラベルをそのまま左端へ置く。
     */
    static HBox titleRow(Label label, Runnable onClose) {
        HBox row = closeRow(onClose);
        row.getChildren().add(0, label);
        return row;
    }

    /** タイトルなしの行（右上の「×」閉じボタンのみ）。 */
    static HBox closeRow(Runnable onClose) {
        Region filler = new Region();
        HBox.setHgrow(filler, Priority.ALWAYS);
        Button close = new Button("×");
        close.getStyleClass().add("panel-close-button");
        close.setOnAction(e -> onClose.run());
        HBox row = new HBox(4, filler, close);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }
}
