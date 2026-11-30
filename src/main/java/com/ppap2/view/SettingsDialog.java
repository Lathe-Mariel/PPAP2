package com.ppap2.view;

import com.ppap2.adapter.AppPreferences;
import com.ppap2.viewmodel.ToolPanelViewModel;

import javafx.geometry.Pos;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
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
 * <p>タブ構成で、「その他」タブに編集者名・スプラッシュ表示設定・
 * ページフローティングパネルの常時表示設定を持つ。
 * OK で確定（{@link AppPreferences} へ永続化）、取消で破棄。
 * アプリケーションのフレーム内に表示する（改修）。</p>
 */
final class SettingsDialog extends Dialog<ButtonType> {

    private final CheckBox splashCheck;
    /** ページフローティングパネルの常時表示設定（改修）。 */
    private final CheckBox floatingPanelCheck;
    /** 編集者名の入力欄（改修。コメント作成者として使う）。 */
    private final TextField authorField;
    private final ToolPanelViewModel tools;

    SettingsDialog(Window owner, ToolPanelViewModel tools) {
        this.tools = tools;
        if (owner != null) {
            initOwner(owner);
        }
        setTitle("設定");
        setHeaderText(null);

        // 編集者名（改修）。コメント作成者として使う名前を設定し、永続化する。
        authorField = new TextField(tools.getAuthor());
        authorField.setPromptText(ToolPanelViewModel.DEFAULT_AUTHOR);
        authorField.setPrefColumnCount(16);
        HBox.setHgrow(authorField, Priority.ALWAYS);
        Label authorLabel = new Label("編集者名:");
        HBox authorRow = new HBox(8, authorLabel, authorField);
        authorRow.setAlignment(Pos.CENTER_LEFT);
        authorRow.getStyleClass().add("settings-author-row");

        splashCheck = new CheckBox("スプラッシュを表示");
        splashCheck.setSelected(AppPreferences.loadShowSplash());

        // 改修: ページ選択・ズームのフローティングパネルを常時表示する
        floatingPanelCheck = new CheckBox("ページフローティングパネルを常時表示");
        floatingPanelCheck.setSelected(tools.isAlwaysShowPagePanel());

        TabPane tabs = new TabPane();
        tabs.getStyleClass().add("settings-tabs");
        Tab otherTab = new Tab("その他");
        otherTab.setClosable(false);
        VBox box = new VBox(10, authorRow, splashCheck, floatingPanelCheck);
        box.getStyleClass().add("settings-box");
        otherTab.setContent(box);
        tabs.getTabs().add(otherTab);

        getDialogPane().setContent(tabs);
        getDialogPane().setPrefWidth(440);
        getDialogPane().setPrefHeight(280);
        getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
    }

    /** 表示し、OK のときだけ設定を永続化する。 */
    void showAndApply() {
        showAndWait().filter(button -> button == ButtonType.OK).ifPresent(button -> {
            // 空欄は既定の編集者名に正規化してから永続化する（改修）
            tools.setAuthor(authorField.getText());
            AppPreferences.saveAuthorName(tools.getAuthor());
            AppPreferences.saveShowSplash(splashCheck.isSelected());
            // 改修: ページフローティングパネルの常時表示
            tools.setAlwaysShowPagePanel(floatingPanelCheck.isSelected());
            AppPreferences.saveAlwaysShowPagePanel(
                    floatingPanelCheck.isSelected());
        });
    }
}
