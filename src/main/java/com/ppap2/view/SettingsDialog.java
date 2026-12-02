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

import java.util.function.IntConsumer;

import com.ppap2.adapter.AppPreferences;
import com.ppap2.viewmodel.ToolPanelViewModel;

import javafx.geometry.Pos;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

/**
 * 設定ダイアログ（改修）。
 *
 * <p>タブ構成で、「表示」タブに文字サイズ・スプラッシュ表示設定・
 * ページフローティングパネルの常時表示設定・コンテキストメニューの
 * プロパティ表示設定を、「その他」タブに作成者名を持つ。
 * OK で確定（{@link AppPreferences} へ永続化）、取消で破棄。
 * アプリケーションのフレーム内に表示する（改修）。</p>
 */
final class SettingsDialog extends Dialog<ButtonType> {

    private final CheckBox splashCheck;
    /** ページフローティングパネルの常時表示設定（改修）。 */
    private final CheckBox floatingPanelCheck;
    /** コンテキストメニューにプロパティを表示する設定（改修）。 */
    private final CheckBox propertiesCheck;
    /** アプリ全体の文字サイズ（改修）。 */
    private final ComboBox<String> fontSizeCombo;
    /** 文字サイズ変更時に呼ぶ処理（改修）。 */
    private final IntConsumer onFontSizeChanged;
    /** 作成者名の入力欄（改修。コメント作成者として使う）。 */
    private final TextField authorField;
    private final ToolPanelViewModel tools;

    /** 文字サイズの選択肢（px）。 */
    private static final int[] UI_FONT_SIZES = {11, 13, 15, 17};
    private static final String[] UI_FONT_LABELS = {"小", "標準", "大", "特大"};

    SettingsDialog(Window owner, ToolPanelViewModel tools,
            IntConsumer onFontSizeChanged) {
        this.tools = tools;
        this.onFontSizeChanged = onFontSizeChanged;
        if (owner != null) {
            initOwner(owner);
        }
        setTitle("設定");
        setHeaderText(null);

        // 作成者名（改修）。コメント作成者として使う名前を設定し、永続化する。
        authorField = new TextField(tools.getAuthor());
        authorField.setPromptText(ToolPanelViewModel.DEFAULT_AUTHOR);
        authorField.setPrefColumnCount(16);
        HBox.setHgrow(authorField, Priority.ALWAYS);
        Label authorLabel = new Label("作成者名:");
        HBox authorRow = new HBox(8, authorLabel, authorField);
        authorRow.setAlignment(Pos.CENTER_LEFT);
        authorRow.getStyleClass().add("settings-author-row");

        // アプリ全体の文字サイズ（改修）
        fontSizeCombo = new ComboBox<>();
        fontSizeCombo.getItems().addAll(UI_FONT_LABELS);
        fontSizeCombo.setValue(labelForSize(AppPreferences.loadUiFontSize()));
        Label fontSizeLabel = new Label("文字サイズ:");
        HBox fontSizeRow = new HBox(8, fontSizeLabel, fontSizeCombo);
        fontSizeRow.setAlignment(Pos.CENTER_LEFT);

        splashCheck = new CheckBox("スプラッシュを表示");
        splashCheck.setSelected(AppPreferences.loadShowSplash());

        // 改修: ページ選択・ズームのフローティングパネルを常時表示する
        floatingPanelCheck = new CheckBox("ページフローティングパネルを常時表示");
        floatingPanelCheck.setSelected(tools.isAlwaysShowPagePanel());

        // 改修: 全オブジェクトのコンテキストメニューに「プロパティ」を表示する
        propertiesCheck = new CheckBox("コンテキストメニューにプロパティを表示する");
        propertiesCheck.setSelected(tools.isShowContextMenuProperties());

        TabPane tabs = new TabPane();
        tabs.getStyleClass().add("settings-tabs");
        // 「表示」タブ: 画面表示に関する設定
        Tab displayTab = new Tab("表示");
        displayTab.setClosable(false);
        VBox displayBox = new VBox(10, fontSizeRow, splashCheck,
                floatingPanelCheck, propertiesCheck);
        displayBox.getStyleClass().add("settings-box");
        displayTab.setContent(displayBox);
        // 「その他」タブ: 表示以外の設定（作成者名など）
        Tab otherTab = new Tab("その他");
        otherTab.setClosable(false);
        VBox otherBox = new VBox(10, authorRow);
        otherBox.getStyleClass().add("settings-box");
        otherTab.setContent(otherBox);
        tabs.getTabs().addAll(displayTab, otherTab);

        getDialogPane().setContent(tabs);
        getDialogPane().setPrefWidth(460);
        getDialogPane().setPrefHeight(360);
        getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
    }

    /** 表示し、OK のときだけ設定を永続化する。 */
    void showAndApply() {
        showAndWait().filter(button -> button == ButtonType.OK).ifPresent(button -> {
            // 空欄は既定の作成者名に正規化してから永続化する（改修）
            tools.setAuthor(authorField.getText());
            AppPreferences.saveAuthorName(tools.getAuthor());
            AppPreferences.saveShowSplash(splashCheck.isSelected());
            // 改修: ページフローティングパネルの常時表示
            tools.setAlwaysShowPagePanel(floatingPanelCheck.isSelected());
            AppPreferences.saveAlwaysShowPagePanel(
                    floatingPanelCheck.isSelected());
            // 改修: コンテキストメニューのプロパティ表示
            tools.setShowContextMenuProperties(propertiesCheck.isSelected());
            AppPreferences.saveShowContextMenuProperties(
                    propertiesCheck.isSelected());
            // 改修: アプリ全体の文字サイズ
            int fontSize = sizeForLabel(fontSizeCombo.getValue());
            AppPreferences.saveUiFontSize(fontSize);
            if (onFontSizeChanged != null) {
                onFontSizeChanged.accept(fontSize);
            }
        });
    }

    /** 保存値に最も近い選択肢のラベルを返す。 */
    private static String labelForSize(int size) {
        int index = 1; // 既定は「標準」
        int best = Integer.MAX_VALUE;
        for (int i = 0; i < UI_FONT_SIZES.length; i++) {
            int diff = Math.abs(UI_FONT_SIZES[i] - size);
            if (diff < best) {
                best = diff;
                index = i;
            }
        }
        return UI_FONT_LABELS[index];
    }

    /** ラベルに対応する px を返す（不明なら標準=13）。 */
    private static int sizeForLabel(String label) {
        for (int i = 0; i < UI_FONT_LABELS.length; i++) {
            if (UI_FONT_LABELS[i].equals(label)) {
                return UI_FONT_SIZES[i];
            }
        }
        return 13;
    }
}
