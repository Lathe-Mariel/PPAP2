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

import java.time.format.DateTimeFormatter;

import com.ppap2.model.CommentAnnotation;
import com.ppap2.model.CommentStatus;
import com.ppap2.viewmodel.AnnotationViewModel;

import javafx.event.EventHandler;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 * コメントの入力カード（仕様12：本文・作成者・作成日時を表示、編集可）。
 * アイコンのクリックで、ページ上（メインシーン）にインライン表示する。
 * 本文・状態の編集は確定時に1 Undo。
 *
 * <p>改修: 従来は {@link javafx.stage.Popup}（別ウィンドウ）に表示していたが、
 * Popup はオーナーウィンドウのフォーカスを借りるため、メインシーンの
 * フォーカスノード（ページ）に対して IME が有効化されず、日本語の変換中文字列が
 * 画面左上のネイティブ変換窓に出ていた。カードをシーンルート直下の
 * オーバーレイとして表示することで、コメント本文の日本語入力をインライン化する
 * （テキストメモのインラインエディタと同じ {@link InlineImeSupport} を利用）。</p>
 */
public final class CommentPopupView {

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm");
    /** カードを画面端から離す余白。 */
    private static final double MARGIN = 8;

    private final AnnotationViewModel vm;
    private final VBox card = new VBox(6);
    private final Label authorLabel = new Label();
    private final Label dateLabel = new Label();
    private final TextArea body = new TextArea();
    /** 本文の日本語IME未確定文字列をインライン表示するためのセッション。 */
    private final InlineImeSupport.Session imeSession;
    private final ToggleButton statusButton = new ToggleButton("対応済み");

    private CommentAnnotation current;
    /** カードを載せているシーンルート（非表示時は null）。 */
    private Pane host;
    /** カードを表示しているシーン（外側クリック・ESC の監視用）。 */
    private Scene scene;
    /** 外側クリック・ESC の監視をシーンへ登録済みか。 */
    private boolean sceneFiltersInstalled;
    private final EventHandler<MouseEvent> outsidePressHandler = this::handleOutsidePress;
    private final EventHandler<KeyEvent> escapeHandler = this::handleEscape;

    public CommentPopupView(AnnotationViewModel vm) {
        this.vm = vm;

        card.getStyleClass().add("comment-popup");
        card.setManaged(false);

        authorLabel.getStyleClass().add("comment-popup-author");
        dateLabel.getStyleClass().add("comment-popup-date");
        HBox header = new HBox(8, authorLabel, dateLabel);

        body.getStyleClass().add("comment-popup-body");
        body.setPrefRowCount(4);
        body.setPrefColumnCount(24);
        body.setWrapText(true);
        // 日本語IMEの変換前文字列が画面左上に出る問題を防ぎ、本文内に
        // インライン表示する（TextArea は入力メソッドイベントを自前処理しないため）。
        imeSession = InlineImeSupport.install(body);

        statusButton.getStyleClass().add("comment-popup-status");
        statusButton.setOnAction(e -> {
            if (current != null) {
                vm.changeCommentStatus(current,
                        statusButton.isSelected() ? CommentStatus.RESOLVED : CommentStatus.OPEN);
            }
        });

        Button deleteButton = new Button("削除");
        deleteButton.getStyleClass().add("comment-popup-button");
        deleteButton.setOnAction(e -> {
            CommentAnnotation target = current;
            current = null;
            if (target != null) {
                vm.delete(java.util.List.of(target));
            }
            detach();
        });
        Button closeButton = new Button("閉じる");
        closeButton.getStyleClass().add("comment-popup-button");
        closeButton.setOnAction(e -> hide());

        HBox buttons = new HBox(6, statusButton, deleteButton, closeButton);
        HBox.setHgrow(statusButton, Priority.ALWAYS);

        card.getChildren().addAll(header, body, buttons);
    }

    /** コメントを表示する（既に開いていた内容は確定する）。 */
    public void show(CommentAnnotation comment, Node anchor) {
        commit();
        if (anchor == null || anchor.getScene() == null
                || !(anchor.getScene().getRoot() instanceof Pane pane)) {
            return;
        }
        current = comment;
        authorLabel.setText(comment.getAuthor().isEmpty() ? "作成者なし" : comment.getAuthor());
        dateLabel.setText(comment.getCreatedAt() == null ? ""
                : comment.getCreatedAt().format(DATE_FORMAT));
        body.setText(comment.getText());
        imeSession.reset();
        statusButton.setSelected(comment.getStatus() == CommentStatus.RESOLVED);

        if (host != pane) {
            detach();
            host = pane;
            scene = anchor.getScene();
            host.getChildren().add(card);
            installSceneFilters(scene, pane);
        } else {
            // 既に表示中の場合は最前面へ（兄弟の順序を入れ替える）
            host.getChildren().remove(card);
            host.getChildren().add(card);
        }
        layoutCard(anchor);
        body.requestFocus();
        body.selectEnd();
    }

    /**
     * 外側クリック・ESC の監視をシーンへ登録する。
     * 表示直後の MOUSE_PRESSED（コメント作成時の押下）で即座に閉じてしまわないよう、
     * 次のパルスで登録する。
     */
    private void installSceneFilters(Scene targetScene, Pane targetHost) {
        javafx.application.Platform.runLater(() -> {
            if (host == targetHost && scene == targetScene && !sceneFiltersInstalled) {
                targetScene.addEventFilter(MouseEvent.MOUSE_PRESSED, outsidePressHandler);
                targetScene.addEventFilter(KeyEvent.KEY_PRESSED, escapeHandler);
                sceneFiltersInstalled = true;
            }
        });
    }

    /** カードをコメントアイコンの右側へ配置し、画面内に収める。 */
    private void layoutCard(Node anchor) {
        card.applyCss();
        card.autosize();
        Bounds sb = anchor.localToScene(anchor.getBoundsInLocal());
        Bounds rb = host.sceneToLocal(sb);
        double w = card.getWidth();
        double h = card.getHeight();
        double x = rb.getMaxX() + 6;
        double y = rb.getMinY() - 4;
        x = Math.max(MARGIN, Math.min(x, host.getWidth() - w - MARGIN));
        y = Math.max(MARGIN, Math.min(y, host.getHeight() - h - MARGIN));
        card.relocate(x, y);
    }

    /** カード外のクリックで確定して閉じる（Popup の autoHide 相当）。 */
    private void handleOutsidePress(MouseEvent e) {
        if (host == null) {
            return;
        }
        if (e.getTarget() instanceof Node target) {
            for (Node n = target; n != null; n = n.getParent()) {
                if (n == card) {
                    return; // カード内のクリック
                }
            }
        }
        hide();
    }

    /** ESC で確定して閉じる。 */
    private void handleEscape(KeyEvent e) {
        if (host != null && e.getCode() == KeyCode.ESCAPE) {
            hide();
            e.consume();
        }
    }

    public void hide() {
        commit();
        detach();
    }

    /** カードをシーンルートから外し、外側クリック・ESC の監視を解除する。 */
    private void detach() {
        if (host != null) {
            host.getChildren().remove(card);
        }
        if (scene != null && sceneFiltersInstalled) {
            scene.removeEventFilter(MouseEvent.MOUSE_PRESSED, outsidePressHandler);
            scene.removeEventFilter(KeyEvent.KEY_PRESSED, escapeHandler);
        }
        sceneFiltersInstalled = false;
        host = null;
        scene = null;
    }

    /** 開いているコメントの編集内容を確定する（未変更なら何もしない）。 */
    private void commit() {
        if (current != null) {
            CommentAnnotation target = current;
            current = null;
            vm.changeCommentText(target, body.getText());
        }
    }

    public boolean isShowing() {
        return host != null;
    }
}
