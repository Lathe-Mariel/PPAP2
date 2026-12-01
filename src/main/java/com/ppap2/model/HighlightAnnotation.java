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

/** ハイライト（Subtype=Highlight）。QuadPoints相当の矩形群で保持する。 */
public final class HighlightAnnotation extends PdfAnnotationObject {

    /** 規定の4色 */
    public static final Color YELLOW = Color.rgb(255, 223, 0, 0.40);
    public static final Color GREEN = Color.rgb(0, 210, 80, 0.35);
    public static final Color BLUE = Color.rgb(64, 160, 255, 0.35);
    public static final Color PINK = Color.rgb(255, 105, 180, 0.35);
    /** 他ツール製で色情報が取得できない場合の表示色（赤・仕様14）。 */
    public static final Color OTHER_TOOL_COLOR = Color.rgb(255, 60, 60, 0.40);

    /** PDFユーザー空間の矩形群（行クラスタ単位）。 */
    private final List<Rectangle2D> quads = new ArrayList<>();

    public HighlightAnnotation(PDAnnotation original, Color color, List<Rectangle2D> quads) {
        super(original, union(quads, color), color);
        this.quads.addAll(quads);
    }

    public HighlightAnnotation(List<Rectangle2D> quads, Color color) {
        super(null, union(quads, color), color);
        this.quads.addAll(quads);
    }

    @Override
    public String getSubtype() {
        return "Highlight";
    }

    public List<Rectangle2D> getQuads() {
        return quads;
    }

    /** 行矩形群の複製（Undo 用スナップショット・改修）。 */
    public List<Rectangle2D> copyQuads() {
        return new ArrayList<>(quads);
    }

    /**
     * 行矩形群を置き換える（リサイズ用・改修）。外接矩形（bounds）も再計算する。
     */
    public void setQuads(List<Rectangle2D> newQuads) {
        quads.clear();
        quads.addAll(newQuads);
        setBounds(union(quads, getColor()));
    }

    /** 矩形を移動する（ハイライトは移動不可だが整合のため実装）。 */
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
        return new HighlightAnnotation(new ArrayList<>(quads), getColor());
    }

    @Override
    public boolean sameState(PdfAnnotationObject other) {
        if (!super.sameState(other)) {
            return false;
        }
        List<Rectangle2D> otherQuads = ((HighlightAnnotation) other).quads;
        if (quads.size() != otherQuads.size()) {
            return false;
        }
        for (int i = 0; i < quads.size(); i++) {
            if (!sameRect(quads.get(i), otherQuads.get(i))) {
                return false;
            }
        }
        return true;
    }

    private static Rectangle2D union(List<Rectangle2D> quads, Color color) {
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
