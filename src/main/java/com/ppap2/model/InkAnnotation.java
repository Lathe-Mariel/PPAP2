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

/** 手書き注釈（Subtype=Ink）。複数ストロークで構成される。 */
public final class InkAnnotation extends PdfAnnotationObject {

    private final List<InkStroke> strokes = new ArrayList<>();
    private float strokeWidth;
    /** 不透明度（0.0〜1.0）。 */
    private double opacity;
    /**
     * appearance が Multiply 合成か（改修: Acrobat のハイライト色ペン）。
     * 他ツール製 Ink の /AP（ExtGState の /BM）から読み込み、保存時の
     * appearance 再生成にも引き継ぐ。PPAP2 のペンで新規作成した Ink は false。
     */
    private boolean multiplyBlend;

    public InkAnnotation(PDAnnotation original, Color color, float strokeWidth, double opacity,
            List<InkStroke> strokes) {
        super(original, unionOf(strokes, strokeWidth), color);
        this.strokes.addAll(strokes);
        this.strokeWidth = strokeWidth;
        this.opacity = opacity;
    }

    public InkAnnotation(Color color, float strokeWidth, double opacity) {
        super(null, new Rectangle2D(0, 0, 1, 1), color);
        this.strokeWidth = strokeWidth;
        this.opacity = opacity;
    }

    @Override
    public String getSubtype() {
        return "Ink";
    }

    public List<InkStroke> getStrokes() {
        return strokes;
    }

    public void addStroke(InkStroke stroke) {
        strokes.add(stroke);
        setBounds(unionOf(strokes, strokeWidth));
    }

    public float getStrokeWidth() {
        return strokeWidth;
    }

    public void setStrokeWidth(float strokeWidth) {
        this.strokeWidth = Math.max(0.1f, strokeWidth);
        markDirty();
    }

    public double getOpacity() {
        return opacity;
    }

    public void setOpacity(double opacity) {
        this.opacity = Math.max(0.05, Math.min(1, opacity));
        markDirty();
    }

    /** appearance を Multiply 合成で描くか（Acrobat のハイライト色ペン）。 */
    public boolean isMultiplyBlend() {
        return multiplyBlend;
    }

    /** 読込時の Multiply 合成設定（ユーザー編集ではないため dirty にしない）。 */
    public void initMultiplyBlend(boolean multiplyBlend) {
        this.multiplyBlend = multiplyBlend;
    }

    /** 保存・複製時の Multiply 合成設定。 */
    public void setMultiplyBlend(boolean multiplyBlend) {
        this.multiplyBlend = multiplyBlend;
    }

    @Override
    public void translate(double dx, double dy) {
        List<InkStroke> moved = new ArrayList<>(strokes.size());
        for (InkStroke s : strokes) {
            InkStroke t = new InkStroke();
            for (InkPoint p : s.getPoints()) {
                t.addPoint(new InkPoint(p.getX() + dx, p.getY() + dy, p.getPressure()));
            }
            moved.add(t);
        }
        strokes.clear();
        strokes.addAll(moved);
        super.translate(dx, dy);
    }

    /**
     * 選択ハンドルのドラッグ用に、外接矩形が {@code target} になるようストロークを
     * 比例拡縮する（改修）。線幅は変えず、点の位置だけを拡縮する。
     *
     * <p>外接矩形はストロークの点から線幅分パディングした値なので、パディングを
     * 除いた内容範囲を target の内側へ写すことで、再計算後的確に一致させる。</p>
     */
    public void scaleTo(Rectangle2D target) {
        Rectangle2D old = getBounds();
        double pad = strokeWidth;
        double oldMinX = old.getMinX() + pad;
        double oldMinY = old.getMinY() + pad;
        double oldW = Math.max(0, old.getWidth() - pad * 2);
        double oldH = Math.max(0, old.getHeight() - pad * 2);
        double newMinX = target.getMinX() + pad;
        double newMinY = target.getMinY() + pad;
        double newW = Math.max(0, target.getWidth() - pad * 2);
        double newH = Math.max(0, target.getHeight() - pad * 2);

        List<InkStroke> scaled = new ArrayList<>(strokes.size());
        for (InkStroke s : strokes) {
            InkStroke t = new InkStroke();
            for (InkPoint p : s.getPoints()) {
                // 幅・高さが 0 のストローク（点・水平/垂直線）は中央へ配置する
                double x = oldW > 1e-6
                        ? newMinX + (p.getX() - oldMinX) * newW / oldW
                        : newMinX + newW / 2;
                double y = oldH > 1e-6
                        ? newMinY + (p.getY() - oldMinY) * newH / oldH
                        : newMinY + newH / 2;
                t.addPoint(new InkPoint(x, y, p.getPressure()));
            }
            scaled.add(t);
        }
        strokes.clear();
        strokes.addAll(scaled);
        setBounds(unionOf(strokes, strokeWidth));
    }

    /** ストロークの複製を作る（リサイズの Undo 用・改修）。 */
    public List<InkStroke> copyStrokes() {
        List<InkStroke> copy = new ArrayList<>(strokes.size());
        for (InkStroke s : strokes) {
            InkStroke t = new InkStroke();
            for (InkPoint p : s.getPoints()) {
                t.addPoint(new InkPoint(p.getX(), p.getY(), p.getPressure()));
            }
            copy.add(t);
        }
        return copy;
    }

    /** ストロークを置き換える（Undo/Redo 用・改修）。外接矩形を再計算する。 */
    public void replaceStrokes(List<InkStroke> newStrokes) {
        strokes.clear();
        for (InkStroke s : newStrokes) {
            InkStroke t = new InkStroke();
            for (InkPoint p : s.getPoints()) {
                t.addPoint(new InkPoint(p.getX(), p.getY(), p.getPressure()));
            }
            strokes.add(t);
        }
        setBounds(unionOf(strokes, strokeWidth));
    }

    @Override
    protected PdfAnnotationObject copyInternal() {
        InkAnnotation copy = new InkAnnotation(getColor(), strokeWidth, opacity);
        copy.setMultiplyBlend(multiplyBlend);
        for (InkStroke stroke : strokes) {
            InkStroke copied = new InkStroke();
            for (InkPoint p : stroke.getPoints()) {
                copied.addPoint(new InkPoint(p.getX(), p.getY(), p.getPressure()));
            }
            copy.addStroke(copied);
        }
        return copy;
    }

    @Override
    public boolean sameState(PdfAnnotationObject other) {
        if (!super.sameState(other)) {
            return false;
        }
        InkAnnotation ink = (InkAnnotation) other;
        if (!same(strokeWidth, ink.strokeWidth) || !same(opacity, ink.opacity)
                || strokes.size() != ink.strokes.size()) {
            return false;
        }
        for (int i = 0; i < strokes.size(); i++) {
            List<InkPoint> a = strokes.get(i).getPoints();
            List<InkPoint> b = ink.strokes.get(i).getPoints();
            if (a.size() != b.size()) {
                return false;
            }
            for (int j = 0; j < a.size(); j++) {
                InkPoint pa = a.get(j);
                InkPoint pb = b.get(j);
                if (!same(pa.getX(), pb.getX()) || !same(pa.getY(), pb.getY())
                        || !same(pa.getPressure(), pb.getPressure())) {
                    return false;
                }
            }
        }
        return true;
    }

    private static Rectangle2D unionOf(List<InkStroke> strokes, float strokeWidth) {
        if (strokes == null || strokes.isEmpty()) {
            return new Rectangle2D(0, 0, 1, 1);
        }
        double minX = Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        for (InkStroke s : strokes) {
            for (InkPoint p : s.getPoints()) {
                minX = Math.min(minX, p.getX());
                minY = Math.min(minY, p.getY());
                maxX = Math.max(maxX, p.getX());
                maxY = Math.max(maxY, p.getY());
            }
        }
        double pad = strokeWidth;
        return new Rectangle2D(minX - pad, minY - pad,
                (maxX - minX) + pad * 2, (maxY - minY) + pad * 2);
    }
}
