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

package com.ppap2.model;

import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;

import javafx.geometry.Rectangle2D;
import javafx.scene.paint.Color;

/**
 * 取消し線（Subtype=StrikeOut）。
 *
 * <p>テキストマークアップの一種で、QuadPoints 相当の行矩形群と、行の中央高さに
 * 引く線の色・線幅・不透明度を保持する。Acrobat の appearance と同じく、
 * 各行矩形の左右端を結ぶ直線として描画する。未編集の annotation は保存時に
 * 元の PDAnnotation（appearance 含む）をそのまま温存する。</p>
 */
public final class StrikeoutAnnotation extends PdfAnnotationObject {

    /** 他ツール製で色情報が取得できない場合の表示色（校正赤字）。 */
    public static final Color DEFAULT_COLOR = Color.rgb(220, 40, 40);
    /** /BS に幅が無い場合の PDF 既定線幅。 */
    public static final float DEFAULT_STROKE_WIDTH = 1f;

    /** PDFユーザー空間の矩形群（行クラスタ単位）。 */
    private final List<Rectangle2D> quads = new ArrayList<>();
    private float strokeWidth;
    private final double opacity;

    public StrikeoutAnnotation(PDAnnotation original, Color color, float strokeWidth,
            double opacity, List<Rectangle2D> quads) {
        super(original, union(quads), color == null ? DEFAULT_COLOR : color);
        this.quads.addAll(quads);
        this.strokeWidth = strokeWidth > 0 ? strokeWidth : DEFAULT_STROKE_WIDTH;
        this.opacity = opacity <= 0 ? 1.0 : Math.min(1.0, opacity);
    }

    @Override
    public String getSubtype() {
        return "StrikeOut";
    }

    public List<Rectangle2D> getQuads() {
        return quads;
    }

    /** 行矩形群の複製（Undo 用スナップショット）。 */
    public List<Rectangle2D> copyQuads() {
        return new ArrayList<>(quads);
    }

    /**
     * 行矩形群を置き換える（参照オーバレイの座標変換用）。外接矩形も再計算する。
     */
    public void setQuads(List<Rectangle2D> newQuads) {
        quads.clear();
        quads.addAll(newQuads);
        setBounds(union(quads));
    }

    public float getStrokeWidth() {
        return strokeWidth;
    }

    public double getOpacity() {
        return opacity;
    }

    /** 行矩形を移動する（複製・移動コマンド用）。外接矩形も更新する。 */
    @Override
    public void translate(double dx, double dy) {
        List<Rectangle2D> moved = new ArrayList<>(quads.size());
        for (Rectangle2D q : quads) {
            moved.add(new Rectangle2D(q.getMinX() + dx, q.getMinY() + dy,
                    q.getWidth(), q.getHeight()));
        }
        quads.clear();
        quads.addAll(moved);
        super.translate(dx, dy);
    }

    @Override
    protected PdfAnnotationObject copyInternal() {
        return new StrikeoutAnnotation(null, getColor(), strokeWidth, opacity,
                new ArrayList<>(quads));
    }

    @Override
    public boolean sameState(PdfAnnotationObject other) {
        if (!super.sameState(other)) {
            return false;
        }
        StrikeoutAnnotation strikeout = (StrikeoutAnnotation) other;
        if (!same(strokeWidth, strikeout.strokeWidth)
                || !same(opacity, strikeout.opacity)
                || quads.size() != strikeout.quads.size()) {
            return false;
        }
        for (int i = 0; i < quads.size(); i++) {
            if (!sameRect(quads.get(i), strikeout.quads.get(i))) {
                return false;
            }
        }
        return true;
    }

    private static Rectangle2D union(List<Rectangle2D> quads) {
        if (quads == null || quads.isEmpty()) {
            return new Rectangle2D(0, 0, 1, 1);
        }
        double minX = Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        for (Rectangle2D q : quads) {
            minX = Math.min(minX, q.getMinX());
            minY = Math.min(minY, q.getMinY());
            maxX = Math.max(maxX, q.getMaxX());
            maxY = Math.max(maxY, q.getMaxY());
        }
        return new Rectangle2D(minX, minY, maxX - minX, maxY - minY);
    }
}
