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

import javafx.animation.PauseTransition;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.event.EventHandler;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.util.Duration;

/**
 * PDF表示領域の下部に重なる横長のフローティングパネル（改修）。
 *
 * <p>スクロールやズーム変更などの通知（{@link #showTransient}）で自動表示され、
 * 4秒後に自動で非表示になる。パネル内のコントロールを操作（フォーカス）した場合は
 * 表示を維持（ピン留め）し、パネル外をクリックした時点で非表示にする。</p>
 *
 * <p>パネル外クリックの検出は、アタッチ先シーン（{@link #attach}）に MOUSE_PRESSED
 * フィルタを置いて行う。パネルのフォーカス喪失後はピンを解除して4秒の自動非表示に
 * 戻る（コンボボックスのドロップダウン選択など、一時的にフォーカスが外れても
 * カウントがやり直されるだけで表示は続く）。</p>
 */
public final class FloatingPanelView {

    /** 自動非表示までの時間。 */
    private static final Duration HIDE_DELAY = Duration.seconds(4);

    private final HBox panel = new HBox(8);
    private final PauseTransition hideTimer = new PauseTransition(HIDE_DELAY);
    /** 常時表示設定（改修。設定ダイアログの「ページフローティングパネルを常時表示」）。 */
    private final BooleanProperty alwaysShow = new SimpleBooleanProperty(false);
    /** パネル内コントロール操作中（表示を維持する）か。 */
    private boolean pinned;
    /** シーンへ付けた外クリック検出フィルタ（attach で 1回だけ設定する）。 */
    private EventHandler<MouseEvent> outsidePressFilter;

    public FloatingPanelView(Node... controls) {
        panel.getStyleClass().add("floating-panel");
        panel.setAlignment(Pos.CENTER);
        panel.getChildren().addAll(controls);
        panel.setVisible(false);
        // 非表示の間は下のページ操作を邪魔しない（不可視ノードは元々拾わないが、
        // 確実に透過しておく）
        panel.setMouseTransparent(true);
        hideTimer.setOnFinished(e -> hide());
        // パネル内のコントロールにフォーカスがある間は表示を維持する
        panel.focusWithinProperty().addListener((o, ov, focused) -> {
            if (focused) {
                pinned = true;
                hideTimer.stop();
            } else {
                pinned = false;
                if (panel.isVisible() && !alwaysShow.get()) {
                    // フォーカスが離れたら改めて4秒のカウントをやり直す
                    hideTimer.playFromStart();
                }
            }
        });
        // 常時表示のON/OFFを即座に反映する（改修）
        alwaysShow.addListener((o, ov, show) -> {
            if (show) {
                showAlways();
            } else {
                hide();
            }
        });
    }

    /** 常時表示設定へ連動させる（改修）。 */
    public BooleanProperty alwaysShowProperty() {
        return alwaysShow;
    }

    public Node getNode() {
        return panel;
    }

    /** シーンへパネル外クリックの検出を取り付ける（表示状態はビュー側で管理）。 */
    public void attach(Scene scene) {
        if (scene == null || outsidePressFilter != null) {
            return;
        }
        outsidePressFilter = e -> {
            if (panel.isVisible() && !alwaysShow.get() && !contains(e.getTarget())) {
                hide();
            }
        };
        scene.addEventFilter(MouseEvent.MOUSE_PRESSED, outsidePressFilter);
    }

    /**
     * スクロール・ズーム変更などの通知。パネルを表示し、操作中でなければ
     * 4秒後の自動非表示タイマーをやり直す。
     */
    public void showTransient() {
        if (alwaysShow.get()) {
            showAlways();
            return;
        }
        panel.setVisible(true);
        panel.setMouseTransparent(false);
        if (!pinned) {
            hideTimer.playFromStart();
        }
    }

    /** パネルを直ちに非表示にする（常時表示設定中は表示を維持する）。 */
    public void hide() {
        if (alwaysShow.get()) {
            showAlways();
            return;
        }
        hideTimer.stop();
        pinned = false;
        panel.setVisible(false);
        panel.setMouseTransparent(true);
    }

    /** 常時表示状態にする（自動非表示タイマーを止める・改修）。 */
    private void showAlways() {
        hideTimer.stop();
        pinned = false;
        panel.setVisible(true);
        panel.setMouseTransparent(false);
    }

    /** 表示中か。 */
    public boolean isShowing() {
        return panel.isVisible();
    }

    /** クリックなどのイベントターゲットがパネル内のノードか。 */
    public boolean contains(Object eventTarget) {
        Node node = eventTarget instanceof Node n ? n : null;
        while (node != null) {
            if (node == panel) {
                return true;
            }
            node = node.getParent();
        }
        return false;
    }
}
