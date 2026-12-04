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

package com.ppap2.viewmodel;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;

import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

/**
 * AI校正を実行するターミナルの表示内容（改修）。
 *
 * <p>エージェントの stdout/stderr を1行ずつ受け取り、UI スレッドでまとめて
 * ログへ追記する。実行中の出力はバックグラウンドの読み取りスレッドから届く。</p>
 */
public final class AiTerminalSession {

    /** ログの最大文字数（超えたら古い出力を切り詰める）。 */
    private static final int MAX_LOG_CHARS = 300_000;

    private final String agentName;
    /** ターミナルウィンドウを表示するか（設定の「ターミナルを表示」・改修）。 */
    private final boolean terminalVisible;
    private final StringProperty log = new SimpleStringProperty("");
    private final StringProperty status = new SimpleStringProperty("実行中...");
    private final BooleanProperty running = new SimpleBooleanProperty(true);
    private final ConcurrentLinkedQueue<String> pending = new ConcurrentLinkedQueue<>();
    private final AtomicBoolean drainScheduled = new AtomicBoolean();

    /**
     * @param agentName 表示するエージェント名
     * @param command   設定されている起動コード
     * @param imageMode PDF を画像で渡すモードか
     */
    public AiTerminalSession(String agentName, String command, boolean imageMode) {
        this(agentName, command, imageMode, true);
    }

    /**
     * @param agentName       表示するエージェント名
     * @param command         設定されている起動コード
     * @param imageMode       PDF を画像で渡すモードか
     * @param terminalVisible ターミナルウィンドウを表示するか（改修）
     */
    public AiTerminalSession(String agentName, String command, boolean imageMode,
            boolean terminalVisible) {
        this.agentName = agentName == null ? "" : agentName;
        this.terminalVisible = terminalVisible;
        StringBuilder header = new StringBuilder();
        header.append("=== AI校正を開始 ===\n");
        header.append("エージェント: ").append(this.agentName).append('\n');
        header.append("起動コード: ").append(command == null ? "" : command).append('\n');
        header.append("入力: ").append(imageMode ? "ページ画像（JPEG）" : "PDF テキスト")
                .append('\n');
        header.append("----------------------------------------\n");
        log.set(header.toString());
    }

    public String agentName() {
        return agentName;
    }

    /** ターミナルウィンドウを表示する設定か（改修）。 */
    public boolean isTerminalVisible() {
        return terminalVisible;
    }

    public StringProperty logProperty() {
        return log;
    }

    public StringProperty statusProperty() {
        return status;
    }

    public BooleanProperty runningProperty() {
        return running;
    }

    public boolean isRunning() {
        return running.get();
    }

    /** エージェントの出力1行を追加する（読み取りスレッドから呼ばれる）。 */
    public void appendOutput(boolean standardError, String line) {
        append((standardError ? "[stderr] " : "") + line + '\n');
    }

    /** アプリ側のメッセージを追加する（改修）。 */
    public void appendSystem(String text) {
        append(text + '\n');
    }

    /** 実行完了・中止・エラーを記録する。 */
    public void finish(String statusText) {
        Runnable task = () -> {
            status.set(statusText);
            running.set(false);
            appendToLog("\n=== " + statusText + " ===\n");
        };
        if (Platform.isFxApplicationThread()) {
            task.run();
        } else {
            try {
                Platform.runLater(task);
            } catch (IllegalStateException ignore) {
                // アプリ終了中は表示を更新しない
            }
        }
    }

    private void append(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        pending.add(text);
        if (drainScheduled.compareAndSet(false, true)) {
            try {
                Platform.runLater(this::drain);
            } catch (IllegalStateException ignore) {
                // アプリ終了中は表示を更新しない
                drainScheduled.set(false);
            }
        }
    }

    private void drain() {
        StringBuilder batch = new StringBuilder();
        String item;
        while ((item = pending.poll()) != null) {
            batch.append(item);
        }
        if (batch.length() > 0) {
            appendToLog(batch.toString());
        }
        drainScheduled.set(false);
        if (!pending.isEmpty() && drainScheduled.compareAndSet(false, true)) {
            try {
                Platform.runLater(this::drain);
            } catch (IllegalStateException ignore) {
                // アプリ終了中は表示を更新しない
                drainScheduled.set(false);
            }
        }
    }

    private void appendToLog(String text) {
        String next = log.get() + text;
        if (next.length() > MAX_LOG_CHARS) {
            next = "[... 古い出力を省略 ...]\n"
                    + next.substring(next.length() - MAX_LOG_CHARS);
        }
        log.set(next);
    }
}
