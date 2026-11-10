package com.ppap2.view;

import com.ppap2.adapter.AppPreferences;

import javafx.animation.PauseTransition;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.util.Duration;

/**
 * 起動時のスプラッシュ画面（改修）。
 *
 * <p>「PPAP」の文字と「次から表示しない」チェックボックスを表示する。
 * 画像は後で用意する予定のため、現時点では文字のみ。一定時間の経過または
 * クリックで閉じ、閉じる際にチェックボックスの状態を永続化する。</p>
 */
final class SplashView {

    /** 自動で閉じるまでの時間。 */
    private static final Duration AUTO_CLOSE = Duration.seconds(3);

    private SplashView() {
    }

    /** 表示設定（{@link AppPreferences}）に従ってスプラッシュを表示し、
     * 閉じたタイミングで onClosed を実行する。
     * スプラッシュを出さない場合は直ちに実行する。 */
    static void showIfNeeded(Runnable onClosed) {
        if (!AppPreferences.loadShowSplash()) {
            onClosed.run();
            return;
        }
        Label title = new Label("PPAP");
        title.getStyleClass().add("splash-title");
        CheckBox skipCheck = new CheckBox("次から表示しない");
        skipCheck.getStyleClass().add("splash-check");

        VBox box = new VBox(14, title, skipCheck);
        box.setAlignment(Pos.CENTER);
        StackPane root = new StackPane(box);
        root.getStyleClass().add("splash-pane");

        Scene scene = new Scene(root, 360, 220);
        scene.getStylesheets().add(
                SplashView.class.getResource("/css/app.css").toExternalForm());

        Stage stage = new Stage(StageStyle.UNDECORATED);
        // 背景クリックで閉じる（チェックボックス上のクリックはイベントが
        // 消費されるため閉じず、チェック操作ができる）
        root.addEventFilter(MouseEvent.MOUSE_CLICKED, e -> stage.close());
        stage.setScene(scene);
        stage.setAlwaysOnTop(true);
        stage.centerOnScreen();
        // 閉じるタイミング（自動・クリック共通）でチェック状態を永続化し、
        // アプリ画面を表示する
        stage.setOnHiding(e -> {
            AppPreferences.saveShowSplash(!skipCheck.isSelected());
            onClosed.run();
        });

        PauseTransition autoClose = new PauseTransition(AUTO_CLOSE);
        autoClose.setOnFinished(e -> stage.close());
        autoClose.play();
        stage.show();
    }
}
