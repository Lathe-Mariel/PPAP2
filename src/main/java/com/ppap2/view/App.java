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

import com.ppap2.adapter.AppPreferences;

import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.MouseEvent;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;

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
        // 改修: 前回終了時のウィンドウサイズを復元する。
        // 未保存（初回起動など）なら Scene の既定サイズのままにする。
        double savedWidth = AppPreferences.loadWindowWidth(-1);
        if (savedWidth > 0) {
            primaryStage.setWidth(savedWidth);
        }
        double savedHeight = AppPreferences.loadWindowHeight(-1);
        if (savedHeight > 0) {
            primaryStage.setHeight(savedHeight);
        }
        // 改修: 終了時のウィンドウサイズを永続化する。
        // WINDOW_HIDING は閉じる操作が承諾されたときだけ発火するため、
        // 未保存確認でキャンセルした場合は保存しない。
        primaryStage.addEventHandler(WindowEvent.WINDOW_HIDING,
                e -> AppPreferences.saveWindowSize(
                        primaryStage.getWidth(), primaryStage.getHeight()));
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
