package com.ppap2.view;

import com.ppap2.adapter.AppPreferences;

import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

/**
 * 設定ダイアログ（改修）。
 *
 * <p>タブ構成で、現在は「その他」タブにスプラッシュ表示設定を持つ。
 * OK で確定（{@link AppPreferences} へ永続化）、取消で破棄。
 * アプリケーションのフレーム内に表示する（改修）。</p>
 */
final class SettingsDialog extends Dialog<ButtonType> {

    private final CheckBox splashCheck;

    SettingsDialog(Window owner) {
        if (owner != null) {
            initOwner(owner);
        }
        setTitle("設定");
        setHeaderText(null);

        splashCheck = new CheckBox("スプラッシュを表示");
        splashCheck.setSelected(AppPreferences.loadShowSplash());

        TabPane tabs = new TabPane();
        tabs.getStyleClass().add("settings-tabs");
        Tab otherTab = new Tab("その他");
        otherTab.setClosable(false);
        VBox box = new VBox(10, splashCheck);
        box.getStyleClass().add("settings-box");
        otherTab.setContent(box);
        tabs.getTabs().add(otherTab);

        getDialogPane().setContent(tabs);
        getDialogPane().setPrefWidth(440);
        getDialogPane().setPrefHeight(260);
        getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
    }

    /** 表示し、OK のときだけ設定を永続化する。 */
    void showAndApply() {
        showAndWait().filter(button -> button == ButtonType.OK).ifPresent(button ->
                AppPreferences.saveShowSplash(splashCheck.isSelected()));
    }
}
