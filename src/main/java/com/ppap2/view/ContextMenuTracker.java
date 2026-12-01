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

import javafx.scene.Node;
import javafx.scene.control.ContextMenu;

/**
 * コンテキストメニューの表示・非表示を追跡し、「メニューを消すためのクリック」を
 * 判定する（改修）。
 *
 * <p>コンテキストメニュー表示中にメニュー外をクリックした場合、そのクリックは
 * メニューを消すだけに留め、通常の操作（選択・作成・移動など）へ渡さない。
 * メニューが表示されている間のクリックは JavaFX によってメニューが自動的に
 * 隠されるため、呼び出し側は {@link #isDismissClick()} が true を返したら
 * イベントを消費して操作を実行しなければよい。</p>
 */
public final class ContextMenuTracker {

    /** 現在表示中のコンテキストメニュー。 */
    private static ContextMenu activeMenu;
    /** 最後にメニューが閉じた時刻（ナノ秒）。0 = 判定不要。 */
    private static long hiddenNanos;
    /** 直前の押下が「メニューを消すためのクリック」だった場合 true。そのクリックの
     *  release 時に発火するコンテキストメニュー要求も無視するために使う。 */
    private static boolean pendingDismissRelease;

    /**
     * 「閉じた直後」とみなす猶予（ナノ秒）。押下イベントの配送とメニューの
     * 自動非表示との順序は保証されないため、閉じてからの経過時間でも判定する。
     */
    private static final long GRACE_NANOS = 100_000_000;

    private ContextMenuTracker() {
    }

    /** コンテキストメニューを追跡付きで表示する（アプリ内の全 ContextMenu はこれ経由で表示する）。 */
    public static void show(ContextMenu menu, Node owner, double screenX, double screenY) {
        menu.showingProperty().addListener((obs, was, showing) -> {
            if (showing) {
                activeMenu = menu;
                hiddenNanos = 0;
            } else if (activeMenu == menu) {
                activeMenu = null;
                hiddenNanos = System.nanoTime();
            }
        });
        menu.show(owner, screenX, screenY);
    }

    /**
     * 押下イベント用の判定。この押下が「メニューを消すためのもの」か。true の場合、
     * 呼び出し側は押下を消費して通常の操作を無視する（メニューは自動的に消える）。
     * 同時に、このクリックの release 時に発火するコンテキストメニュー要求も
     * 無視できるよう印を付ける（1回のクリックで「消す→また開く」を防ぐ）。
     */
    public static boolean pressDismissesMenu() {
        pendingDismissRelease = menuShowingOrJustHidden();
        return pendingDismissRelease;
    }

    /**
     * コンテキストメニュー要求（CONTEXT_MENU_REQUESTED）イベント用の判定。
     * 直前の押下がメニュー消去クリックだった、またはメニュー表示中/表示直後なら
     * true（要求を無視する）。テキスト選択ツールでは選択解除等の副作用を持つ
     * ハンドラが release 時に走るため、押下と release を同一クリックとして扱う。
     */
    public static boolean suppressContextMenuRequest() {
        if (pendingDismissRelease) {
            pendingDismissRelease = false;
            return true;
        }
        return menuShowingOrJustHidden();
    }

    /** メニュー表示中、または閉じてから猶予時間以内か。 */
    private static boolean menuShowingOrJustHidden() {
        if (activeMenu != null && activeMenu.isShowing()) {
            return true;
        }
        if (hiddenNanos != 0 && System.nanoTime() - hiddenNanos <= GRACE_NANOS) {
            hiddenNanos = 0;
            return true;
        }
        return false;
    }
}
