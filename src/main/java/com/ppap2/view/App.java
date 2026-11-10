package com.ppap2.view;

import javafx.application.Application;
import javafx.scene.Scene;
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
        primaryStage.setScene(scene);
        // スプラッシュが消えてからアプリの画面を表示する（改修）
        SplashView.showIfNeeded(primaryStage::show);
    }

    public static void main(String[] args) {
        launch(args);
    }
}
