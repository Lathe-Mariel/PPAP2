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

import javafx.scene.Group;
import javafx.scene.input.MouseEvent;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Ellipse;

/**
 * Xeyes（改修）: マウスポインタを追う目玉。
 *
 * <p>X Window のデモ xeyes の JavaFX 版。白目（楕円）2つと黒目（円）2つで構成され、
 * シーン上のマウスポインタの方向へ黒目を移動させる。ポインタが目に近いときは
 * 移動量を縮め、遠いときは最大移動量で向きだけ変える（元の xeyes と同じ挙動）。</p>
 */
final class XeyesNode extends Group {

    /** 黒目の移動に使う目の中心（ローカル座標）。 */
    private final Ellipse eyeLeft;
    private final Ellipse eyeRight;
    private final Circle pupilLeft;
    private final Circle pupilRight;
    /** 黒目が白目からはみ出ないための最大移動量。 */
    private final double maxOffset;

    /**
     * @param size ボタンに表示する全体のサイズ（幅＝高さ）。2つの目を横に並べる。
     */
    XeyesNode(double size) {
        double eyeRx = size * 0.19 * 1.2;  // 白目の横半径（改修: 1.1倍）
        double eyeRy = size * 0.23 * 1.4;  // 白目の縦半径（改修: 1.4倍）
        double pupilR = size * 0.075;    // 黒目の半径
        double gap = eyeRx * 1.1;        // 左右の目の間隔（中心間の半分）
        double cy = size / 2;

        eyeLeft = new Ellipse(size / 2 - gap, cy, eyeRx, eyeRy);
        eyeRight = new Ellipse(size / 2 + gap, cy, eyeRx, eyeRy);
        for (Ellipse eye : new Ellipse[]{eyeLeft, eyeRight}) {
            eye.getStyleClass().add("xeyes-eye");
            eye.setStyle("-fx-fill: white; -fx-stroke: #333333; -fx-stroke-width: 1;");
        }

        pupilLeft = new Circle(eyeLeft.getCenterX(), cy, pupilR);
        pupilRight = new Circle(eyeRight.getCenterX(), cy, pupilR);
        for (Circle pupil : new Circle[]{pupilLeft, pupilRight}) {
            pupil.getStyleClass().add("xeyes-pupil");
            pupil.setStyle("-fx-fill: #111111;");
        }

        maxOffset = eyeRx - pupilR - 0.5;

        // レイアウトサイズをアイコンボタン（「選択」等の40×40画像）と同じにするため、
        // 全体サイズの透明な矩形を含める（ボタンの大きさはグラフィックの
        // レイアウトバウンズで決まるため、これで他のアイコンボタンと同一になる）
        javafx.scene.shape.Rectangle bounds = new javafx.scene.shape.Rectangle(0, 0, size, size);
        bounds.setFill(javafx.scene.paint.Color.TRANSPARENT);
        getChildren().addAll(bounds, eyeLeft, eyeRight, pupilLeft, pupilRight);
    }

    /**
     * シーンへ追加されたときにマウス追跡を開始する。
     * ボタンがシーンヘ追加される前に呼ばれることを想定し、シーンの変化を監視する。
     */
    void installTracking() {
        sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (newScene != null) {
                newScene.addEventFilter(MouseEvent.MOUSE_MOVED,
                        e -> lookAt(e.getSceneX(), e.getSceneY()));
                newScene.addEventFilter(MouseEvent.MOUSE_DRAGGED,
                        e -> lookAt(e.getSceneX(), e.getSceneY()));
            }
        });
    }

    /** マウスポインタ（シーン座標）を向くように黒目を動かす。 */
    private void lookAt(double sceneX, double sceneY) {
        movePupil(pupilLeft, eyeLeft, sceneX, sceneY);
        movePupil(pupilRight, eyeRight, sceneX, sceneY);
    }

    /** 1つの黒目を、目の中心からポインタ方向へ最大 maxOffset まで移動させる。 */
    private void movePupil(Circle pupil, Ellipse eye, double sceneX, double sceneY) {
        javafx.geometry.Point2D center = eye.localToScene(
                eye.getCenterX(), eye.getCenterY());
        double dx = sceneX - center.getX();
        double dy = sceneY - center.getY();
        double dist = Math.hypot(dx, dy);
        // ポインタに近いときは移動量を縮め、遠いときは最大移動量で向きだけ変える
        double mag = Math.min(dist, maxOffset);
        double sx = dist == 0 ? 0 : mag / dist;
        pupil.setCenterX(eye.getCenterX() + dx * sx);
        pupil.setCenterY(eye.getCenterY() + dy * sx);
    }
}
