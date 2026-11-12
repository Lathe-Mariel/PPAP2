package com.ppap2.view;

import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.MouseEvent;
import javafx.stage.Stage;

/**
 * PPAP2 PDF校正・レビューシステムのエントリポイント。
 */
public class App extends Application {

    @Override
    public void start(Stage primaryStage) {
        MainView mainView = new MainView(primaryStage);
        Scene scene = new Scene(mainView.getRoot(), 1280, 800);
        scene.getStylesheets().add(getClass().getResource("/css/app.css").toExternalForm());
        // 改修: コンテキストメニュー表示中にメニュー外をクリックした場合、
        // そのクリックはメニューを消すだけに留め、通常の操作（選択・作成など）
        // は実行しない。シーン全体のフィルタで消費して下位のノードへ渡さない。
        // 押下がメニュー消去クリックだった場合、その release 時に発火する
        // コンテキストメニュー要求（テキスト選択の選択解除・再表示等の副作用を持つ）
        // も同じクリックとして無視する。ツールの種類によらず一律に適用される。
        scene.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
            if (ContextMenuTracker.pressDismissesMenu()) {
                e.consume();
            }
        });
        scene.addEventFilter(ContextMenuEvent.CONTEXT_MENU_REQUESTED, e -> {
            if (ContextMenuTracker.suppressContextMenuRequest()) {
                e.consume();
            }
        });
        primaryStage.setScene(scene);
        // Xeyes（改修）: 2倍カーソル（実カーソルを隠してマウス追従の矢印を描く）を
        // シーンへ組み込む。XeyesボタンのON/OFFで有効化される
        XeyesCursor.attach(scene);
        // スプラッシュが消えてからアプリの画面を表示する（改修）
        SplashView.showIfNeeded(primaryStage::show);
    }

    public static void main(String[] args) {
        launch(args);
    }
}
