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

import javafx.event.EventHandler;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.scene.control.TextInputControl;
import javafx.scene.input.InputMethodEvent;
import javafx.scene.input.InputMethodRequests;
import javafx.scene.input.InputMethodTextRun;

/**
 * JavaFX の {@link TextInputControl}（TextArea / TextField）で日本語IMEの
 * 未確定文字列（コンポジション）をインライン表示するための補助。
 *
 * <p>JavaFX の TextInputControl は入力メソッドイベントを自前処理しないため、
 * 標準では Windows のネイティブ変換窓（位置未指定 → 画面左上）に未確定文字列が
 * 表示されてしまう。{@link InputMethodRequests} と
 * {@code onInputMethodTextChanged} の両方を設定すると Scene が
 * enableInputMethodEvents(true) を呼び、未確定文字列が
 * {@link InputMethodEvent} としてコントロールへ届くので、本文へ描き込んで
 * インライン表示できる。</p>
 */
final class InlineImeSupport {

    private InlineImeSupport() {
    }

    /**
     * コントロールへインラインIME処理を設定する。
     *
     * @return 未確定状態を破棄するためのセッション（本文を外部から差し替えたときに
     *         {@link Session#reset()} を呼ぶ）
     */
    static Session install(TextInputControl control) {
        Handler handler = new Handler(control);
        control.setInputMethodRequests(new Requests(control));
        control.setOnInputMethodTextChanged(handler);
        return new Session(handler);
    }

    /** インストールしたハンドラの状態をリセットするためのハンドル。 */
    static final class Session {

        private final Handler handler;

        private Session(Handler handler) {
            this.handler = handler;
        }

        /** 未確定文字列の追跡状態を破棄する（本文を setText で差し替えた直後など）。 */
        void reset() {
            handler.reset();
        }
    }

    /** 入力メソッド要求（変換候補窓の表示位置など）。 */
    private static final class Requests implements InputMethodRequests {

        private final TextInputControl control;

        private Requests(TextInputControl control) {
            this.control = control;
        }

        @Override
        public Point2D getTextLocation(int offset) {
            Bounds screen = control.localToScreen(control.getBoundsInLocal());
            if (screen == null) {
                return new Point2D(0, 0);
            }
            return new Point2D(screen.getMinX() + 4, screen.getMinY() + 4);
        }

        @Override
        public int getLocationOffset(int x, int y) {
            return 0;
        }

        @Override
        public void cancelLatestCommittedText() {
            // 確定取り消し要求には対応しない
        }

        @Override
        public String getSelectedText() {
            return control.getSelectedText();
        }
    }

    /** IMEの未確定文字列（コンポジション）をコントロール本文へインライン描き込む。 */
    private static final class Handler implements EventHandler<InputMethodEvent> {

        private final TextInputControl control;
        /** 本文内の未確定範囲の開始位置（-1 = コンポジションなし）。 */
        private int compStart = -1;
        /** 未確定範囲の長さ。 */
        private int compLength = 0;

        private Handler(TextInputControl control) {
            this.control = control;
        }

        private void reset() {
            compStart = -1;
            compLength = 0;
        }

        @Override
        public void handle(InputMethodEvent event) {
            // 前回の未確定文字列を取り除く
            int at = compStart >= 0 ? compStart : control.getCaretPosition();
            if (compStart >= 0) {
                int start = Math.min(compStart, control.getLength());
                int end = Math.min(compStart + compLength, control.getLength());
                if (end > start) {
                    control.deleteText(start, end);
                }
                at = start;
                reset();
            }
            String committed = event.getCommitted();
            if (committed != null && !committed.isEmpty()) {
                at = Math.min(at, control.getLength());
                control.insertText(at, committed);
                at += committed.length();
            }
            StringBuilder composed = new StringBuilder();
            for (InputMethodTextRun run : event.getComposed()) {
                composed.append(run.getText());
            }
            if (composed.length() > 0) {
                // 未確定文字列を本文に書き込み、選択表示で示す
                control.insertText(at, composed.toString());
                compStart = at;
                compLength = composed.length();
                control.selectRange(compStart, compStart + compLength);
            } else {
                control.selectRange(at, at);
            }
        }
    }
}
