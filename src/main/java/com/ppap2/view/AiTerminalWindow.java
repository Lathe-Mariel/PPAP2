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

import com.ppap2.viewmodel.AiTerminalSession;

import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.layout.BorderPane;
import javafx.stage.Stage;
import javafx.stage.Window;

/**
 * AI校正の実行内容を表示するターミナルウィンドウ（改修）。
 *
 * <p>エージェントの stdout/stderr をリアルタイムに表示する。モーダルではないため、
 * 表示中も通常の編集・保存操作ができる。ウィンドウを閉じても AI 校正は継続する。</p>
 */
final class AiTerminalWindow {

    private final Stage stage = new Stage();
    private final TextArea textArea = new TextArea();

    AiTerminalWindow(Window owner, AiTerminalSession session) {
        if (owner != null) {
            stage.initOwner(owner);
        }
        stage.setTitle("AI校正ターミナル - " + session.agentName());

        textArea.setEditable(false);
        textArea.setWrapText(false);
        textArea.getStyleClass().add("ai-terminal-text");
        textArea.textProperty().bind(session.logProperty());

        Label status = new Label();
        status.getStyleClass().add("ai-terminal-status");
        status.textProperty().bind(session.statusProperty());

        BorderPane root = new BorderPane();
        root.getStyleClass().add("ai-terminal");
        root.setTop(status);
        root.setCenter(textArea);
        Scene scene = new Scene(root, 820, 480);
        var stylesheet = AiTerminalWindow.class.getResource("/css/app.css");
        if (stylesheet != null) {
            scene.getStylesheets().add(stylesheet.toExternalForm());
        }
        stage.setScene(scene);

        // 出力が追加されたら末尾までスクロールする
        session.logProperty().addListener((o, ov, nv) -> Platform.runLater(() -> {
            textArea.positionCaret(textArea.getLength());
            textArea.setScrollTop(Double.MAX_VALUE);
        }));
    }

    void show() {
        stage.show();
    }

    void close() {
        stage.close();
    }
}
