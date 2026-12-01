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

import javafx.animation.PauseTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.util.Duration;

/**
 * 起動時のスプラッシュ画面（改修）。
 *
 * <p>「PPAP」の文字と「Precise Pen Application for Publishers」のサブタイトル、
 * 「次から表示しない」チェックボックスを表示する。一定時間の経過または
 * クリックで閉じ、閉じる際にチェックボックスの状態を永続化する。</p>
 *
 * <p>改修: Motif風のベベル（上・左が明るく、下・右が暗い）とドロップシャドウで
 * 立体的に表示する。影はウィンドウ外に描画されるため、ステージは透過
 * （TRANSPARENT）にし、余白（splash-holder）の中に本体を浮かせる。</p>
 *
 * <p>改修: ヘルプメニュー「スプラッシュウィンドウを表示」からも表示できる
 * （こちらはクリックで閉じるまで表示が続く）。</p>
 */
final class SplashView {

    /** 自動で閉じるまでの時間。 */
    private static final Duration AUTO_CLOSE = Duration.seconds(3);

    /** ドロップシャドウの描画余地（本体の外周。px）。 */
    private static final double SHADOW_MARGIN = 24;

    /** 本体の幅（改修: 1.3倍に拡大）。 */
    private static final double PANE_WIDTH = 360 * 1.3;

    /** 本体の高さ。 */
    private static final double PANE_HEIGHT = 220;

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
        show(onClosed, AUTO_CLOSE);
    }

    /** スプラッシュを表示する（ヘルプメニュー用）。クリックで閉じる。 */
    static void showFromMenu() {
        show(() -> { }, null);
    }

    /** スプラッシュを表示する。autoClose が null なら自動では閉じない。 */
    private static void show(Runnable onClosed, Duration autoClose) {
        Label title = new Label("PPAP");
        title.getStyleClass().add("splash-title");
        Label subtitle = new Label("Precise Pen Application for Publishers");
        subtitle.getStyleClass().add("splash-subtitle");
        CheckBox skipCheck = new CheckBox("次から表示しない");
        skipCheck.getStyleClass().add("splash-check");

        // 改修: マスコット（Tux）をタイトルの左側に表示する
        ImageView tux = new ImageView(new Image(
                SplashView.class.getResourceAsStream("/image/Tux.png")));
        tux.setFitHeight(120);
        tux.setPreserveRatio(true);
        tux.setSmooth(true);
        StackPane tuxCard = new StackPane(tux);
        tuxCard.getStyleClass().add("splash-tux");
        HBox titleRow = new HBox(12, tuxCard, title);
        titleRow.setAlignment(Pos.CENTER);

        VBox box = new VBox(4, titleRow, subtitle, skipCheck);
        box.setAlignment(Pos.CENTER);
        StackPane root = new StackPane(box);
        root.getStyleClass().add("splash-pane");
        // 影の描画余地を確保する外枠（本体を中央に浮かせる）
        StackPane holder = new StackPane(root);
        holder.getStyleClass().add("splash-holder");
        holder.setPadding(new Insets(SHADOW_MARGIN));

        Scene scene = new Scene(holder,
                PANE_WIDTH + SHADOW_MARGIN * 2, PANE_HEIGHT + SHADOW_MARGIN * 2);
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(
                SplashView.class.getResource("/css/app.css").toExternalForm());

        Stage stage = new Stage(StageStyle.TRANSPARENT);
        // 背景クリックで閉じる（チェックボックス上のクリックはイベントが
        // 消費されるため閉じず、チェック操作ができる）
        holder.addEventFilter(MouseEvent.MOUSE_CLICKED, e -> stage.close());
        stage.setScene(scene);
        stage.setAlwaysOnTop(true);
        stage.centerOnScreen();
        // 閉じるタイミング（自動・クリック共通）でチェック状態を永続化し、
        // アプリ画面を表示する
        stage.setOnHiding(e -> {
            AppPreferences.saveShowSplash(!skipCheck.isSelected());
            onClosed.run();
        });

        if (autoClose != null) {
            PauseTransition autoCloseTimer = new PauseTransition(autoClose);
            autoCloseTimer.setOnFinished(e -> stage.close());
            autoCloseTimer.play();
        }
        stage.show();
    }
}
