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

import java.util.ArrayList;
import java.util.List;

import com.ppap2.model.PdfPage;
import com.ppap2.model.StrikeoutAnnotation;
import com.ppap2.service.PageCoordinateMapper;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;
import javafx.scene.shape.LineTo;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.StrokeLineCap;

/**
 * 取消し線（Subtype=StrikeOut）の表示ノード。
 *
 * <p>Acrobat の appearance と同じく、QuadPoints の各行矩形の中央高さに
 * 左右端を結ぶ直線を描く。テキストへのマークアップであり移動・リサイズは
 * 行わない（選択・色変更・削除が可能）。</p>
 *
 * <p>行矩形の領域には透明の Rectangle を置き、選択枠を文字行の大きさに
 * 合わせるとともに、線上以外をクリックしても選択しやすくする。</p>
 */
public final class StrikeoutNode extends AnnotationNode {

    /** 全行分の取消し線を1つのパスとして描く。 */
    private final Path lines = new Path();
    /** 行矩形の当たり判定・選択枠用（透明塗り）。 */
    private final List<Rectangle> quadAreas = new ArrayList<>();

    public StrikeoutNode(StrikeoutAnnotation model, PdfPage page) {
        super(model, page);
        lines.setFill(null);
        // Acrobat の appearance は 10 M（マイター）の直線。両端は切り落とす
        lines.setStrokeLineCap(StrokeLineCap.BUTT);
        content.getChildren().add(lines);
        updateView();
    }

    @Override
    public StrikeoutAnnotation getModel() {
        return (StrikeoutAnnotation) super.getModel();
    }

    @Override
    protected void layoutFromModel() {
        StrikeoutAnnotation strikeout = getModel();
        lines.getElements().clear();
        content.getChildren().removeAll(quadAreas);
        quadAreas.clear();
        lines.setStroke(strikeout.getColor());
        lines.setStrokeWidth(Math.max(0.3, strikeout.getStrokeWidth()));
        lines.setOpacity(strikeout.getOpacity());
        for (Rectangle2D q : strikeout.getQuads()) {
            Rectangle2D d = PageCoordinateMapper.rectToDisplay(q, page);
            Rectangle area = new Rectangle(d.getMinX(), d.getMinY(),
                    Math.max(1, d.getWidth()), Math.max(1, d.getHeight()));
            area.setFill(Color.TRANSPARENT);
            // 選択枠の大きさにのみ使う（クリックはページ側の当たり判定に任せる）
            area.setMouseTransparent(true);
            quadAreas.add(area);
            double midY = d.getMinY() + d.getHeight() / 2;
            lines.getElements().addAll(
                    new MoveTo(d.getMinX(), midY),
                    new LineTo(d.getMaxX(), midY));
        }
        // 透明矩形を下、線を上に重ねる
        content.getChildren().addAll(0, quadAreas);
    }
}
