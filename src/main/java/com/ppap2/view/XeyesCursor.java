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

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.event.EventHandler;
import javafx.scene.Cursor;
import javafx.scene.Scene;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Pane;
import javafx.scene.shape.ClosePath;
import javafx.scene.shape.LineTo;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;

/**
 * Xeyesボタン（改修）のON/OFF状態と、ON中の2倍サイズカーソルの実装。
 *
 * <p>Windows の JavaFX ImageCursor は 32×32 を超えるサイズの画像を 32×32 へ
 * 縮小して表示するため（{@code ImageCursor.getBestSize()} 参照）、大きな画像を
 * 作っても 2 倍サイズのカーソルにはできない。そのため、実カーソルを非表示
 * （{@link Cursor#NONE}）にして、マウスに追従する 2 倍サイズの矢印ノードを
 * シーン上に描く方式を採る（JavaFX での定番回避策）。
 * アプリウィンドウ内でのみ有効（OS全体のカーソルは変更しない）。
 * ツール選択（{@link com.ppap2.viewmodel.ToolType}）とは独立した
 * 単独のON/OFF（チェックボックス的な動作）を持つ。</p>
 */
final class XeyesCursor {

    /** XeyesボタンのON/OFF状態（改修: ツール選択とは独立した単独のトグル）。 */
    private static final BooleanProperty active =
            new SimpleBooleanProperty(false);

    private XeyesCursor() {
    }

    /** ON/OFF状態（ボタンと双方向バインドする）。 */
    static BooleanProperty activeProperty() {
        return active;
    }

    /** ONか。 */
    static boolean isActive() {
        return active.get();
    }

    /** ON中にノードへ設定するカーソル（実カーソルを隠して自前の矢印を描く）。 */
    static Cursor hiddenCursor() {
        return Cursor.NONE;
    }

    /** 組み込み済みのシーン。 */
    private static Scene scene;
    /** マウスに追従する2倍矢印（シーンルートの最前面・マウス透過）。 */
    private static Path arrow;
    /** マウス移動で矢印を追従させるフィルタ。 */
    private static final EventHandler<MouseEvent> tracker =
            e -> moveArrow(e.getSceneX(), e.getSceneY());

    /** アプリのシーンへ組み込む（起動時に1回呼ぶ）。ON/OFFの切り替えはここで処理する。 */
    static void attach(Scene target) {
        scene = target;
        active.addListener((o, ov, nv) -> apply(nv));
    }

    /** ON/OFFをシーンへ反映する。 */
    private static void apply(boolean on) {
        if (scene == null) {
            return;
        }
        if (on) {
            // 実カーソルを隠す（シーンとルートの両方。ページは
            // AnnotationOverlayController が hiddenCursor を設定する）
            scene.setCursor(Cursor.NONE);
            scene.getRoot().setCursor(Cursor.NONE);
            if (arrow == null) {
                arrow = buildArrow();
            }
            if (arrow.getScene() == null
                    && scene.getRoot() instanceof Pane pane) {
                pane.getChildren().add(arrow);
            }
            scene.addEventFilter(MouseEvent.MOUSE_MOVED, tracker);
            scene.addEventFilter(MouseEvent.MOUSE_DRAGGED, tracker);
            arrow.toFront();
        } else {
            scene.setCursor(null);
            scene.getRoot().setCursor(null);
            scene.removeEventFilter(MouseEvent.MOUSE_MOVED, tracker);
            scene.removeEventFilter(MouseEvent.MOUSE_DRAGGED, tracker);
            if (arrow != null && arrow.getParent() instanceof Pane pane) {
                pane.getChildren().remove(arrow);
            }
        }
    }

    /** 標準の矢印形を2倍の大きさで描いたノード（白縁取り＋黒塗り）。 */
    private static Path buildArrow() {
        // 標準矢印の輪郭の2倍座標: 左辺→斜め上戻り→ノッチ→尾（先端=2,2）
        double u = 2.0;
        Path path = new Path(
                new MoveTo(1 * u, 1 * u),
                new LineTo(1 * u, 16 * u),
                new LineTo(5 * u, 12 * u),
                new LineTo(8 * u, 19 * u),
                new LineTo(10 * u, 18 * u),
                new LineTo(7 * u, 11 * u),
                new LineTo(12 * u, 11 * u),
                new ClosePath());
        path.setStroke(javafx.scene.paint.Color.WHITE);
        path.setStrokeWidth(3);
        path.setFill(javafx.scene.paint.Color.BLACK);
        // 矢印はマウス操作の邪魔をしない（当たり判定なし・レイアウト対象外）
        path.setMouseTransparent(true);
        path.setPickOnBounds(false);
        path.setManaged(false);
        return path;
    }

    /** 矢印の先端がマウス位置へ来るよう移動し、最前面を保つ。 */
    private static void moveArrow(double sceneX, double sceneY) {
        if (arrow == null) {
            return;
        }
        arrow.setTranslateX(sceneX - 2);
        arrow.setTranslateY(sceneY - 2);
        arrow.toFront();
    }
}
